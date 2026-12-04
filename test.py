#!/usr/bin/env python3
"""
Local NeoForge launcher for quick-playing the 1.21.1 test world.
"""

from __future__ import annotations

import argparse
import errno
import hashlib
import io
import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import uuid
from functools import cache
from pathlib import Path

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding="utf-8", errors="replace")
sys.stderr = io.TextIOWrapper(sys.stderr.buffer, encoding="utf-8", errors="replace")

PROJECT_ROOT = Path(__file__).resolve().parent
DOT_MINECRAFT = PROJECT_ROOT / ".minecraft"
VERSIONS_DIR = DOT_MINECRAFT / "versions"
LIBRARIES_DIR = DOT_MINECRAFT / "libraries"
ASSETS_DIR = DOT_MINECRAFT / "assets"

DEFAULT_INSTANCE = "1.21.1-NeoForge"
DEFAULT_USERNAME = "Dev"
DEFAULT_WIDTH = 1600
DEFAULT_HEIGHT = 900
DEFAULT_SMOKE_TIMEOUT = 40
DEFAULT_SMOKE_LOG_LINES = 160
POST_ENTRY_SETTLE_SECONDS = 2.0
QUICKPLAY_MODS_DIR = PROJECT_ROOT / "build" / "quickplay" / "mods"
SMOKE_RUNS_DIR = QUICKPLAY_MODS_DIR.parent / "smoke"
NATIVES_DIR_NAME = "natives-windows-x86_64"
SMOKE_INSTANCE_FILES = (
    "options.txt", "config", "defaultconfigs", "kubejs", "resourcepacks",
    "shaderpacks", "schematics", "tlm_custom_pack", "moonlight-global-datapacks",
)

# Extra -D/-X flags for the game JVM, filled from --jvm-arg. Kept module level because
# build_jvm_args sits behind three launch paths that would all need the parameter threaded through.
EXTRA_JVM_ARGS: list[str] = []

SUCCESS_PATTERNS = (
    re.compile(r"\[Server thread/INFO\](?: \[[^\]]+\])?: .+ logged in with entity id "),
    re.compile(r"\[Server thread/INFO\](?: \[[^\]]+\])?: .+ joined the game"),
    re.compile(r"\[Server thread/INFO\](?: \[[^\]]+\])?: .+加入了游戏"),
)

WORLD_ACCESS_FAILURE_PATTERN = re.compile(
    r"\[Render thread/WARN\](?: \[[^\]]+\])?: Failed to read level (.+) data$"
)
WORLD_LOCK_PATTERN = re.compile(
    r"net\.minecraft\.util\.DirectoryLock\$LockException:|"
    r"java\.io\.IOException: [^\r\n]*(?:"
    r"another process has locked a portion of the file|另一个程序已锁定文件的一部分)",
    re.IGNORECASE,
)

ERROR_PATTERN = re.compile(
    r"\b(ERROR|FATAL)\b|Exception|Caused by:|Mixin apply failed|Crash|Failed to|Unable to",
    re.IGNORECASE,
)


def offline_player_uuid(username: str) -> str:
    """Match Minecraft's UUID.nameUUIDFromBytes("OfflinePlayer:<name>") identity."""
    digest = hashlib.md5(
        f"OfflinePlayer:{username}".encode("utf-8"), usedforsecurity=False
    ).digest()
    return uuid.UUID(bytes=digest, version=3).hex


def read_gradle_properties() -> dict[str, str]:
    props: dict[str, str] = {}
    for line in (PROJECT_ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            props[key.strip()] = value.strip()
    return props


@cache
def find_java() -> str:
    # Gradle quick-play tasks pass their resolved toolchain directly, avoiding a
    # nested Gradle invocation while the parent task waits for this script.
    java_path = os.environ.get("CREATE_BIOTECH_JAVA")
    if not java_path:
        result = subprocess.run(
            [str(PROJECT_ROOT / "gradlew.bat"), "--offline", "--quiet", "printProjectJava"],
            cwd=PROJECT_ROOT,
            check=True,
            capture_output=True,
            text=True,
        )
        prefix = "CREATE_BIOTECH_JAVA="
        java_path = next(
            (line[len(prefix):].strip() for line in result.stdout.splitlines() if line.startswith(prefix)),
            None,
        )
        if not java_path:
            raise RuntimeError("Gradle did not report the project Java executable")

    candidate = Path(java_path)
    if not candidate.is_file():
        raise FileNotFoundError(f"Project Java executable not found: {candidate}")
    return str(candidate)


def maven_to_path(coords: str) -> Path | None:
    parts = coords.split(":")
    if len(parts) < 3:
        return None
    group, artifact, version = parts[:3]
    return Path(group.replace(".", "/")) / artifact / version / f"{artifact}-{version}.jar"


def os_rule_allows(rules: list[dict]) -> bool:
    if not rules:
        return True

    result = False
    for rule in rules:
        action = rule.get("action") == "allow"
        os_info = rule.get("os", {})
        if rule.get("features"):
            continue
        if not os_info:
            result = action
        elif os_info.get("name") == "windows":
            result = action
        elif os_info.get("name") in ("osx", "linux"):
            result = not action
    return result


def feature_rule_allows(rules: list[dict], features: dict[str, bool]) -> bool:
    if not rules:
        return True

    result = False
    for rule in rules:
        action = rule.get("action") == "allow"
        required = rule.get("features", {})
        if not required or all(bool(features.get(k, False)) == bool(v) for k, v in required.items()):
            result = action
    return result


def resolve_version_json(instance: str) -> Path:
    json_path = VERSIONS_DIR / instance / f"{instance}.json"
    if not json_path.exists():
        raise FileNotFoundError(f"Version json not found: {json_path}")
    return json_path


def resolve_game_directory(instance: str) -> Path:
    instance_dir = resolve_version_json(instance).parent
    if (instance_dir / "saves").exists() or (instance_dir / "mods").exists():
        return instance_dir
    return DOT_MINECRAFT


def build_classpath(version_data: dict, instance_dir: Path) -> list[str]:
    entries: list[str] = []
    for library in version_data.get("libraries", []):
        if not os_rule_allows(library.get("rules", [])):
            continue

        artifact = library.get("downloads", {}).get("artifact", {})
        if artifact.get("path"):
            full_path = LIBRARIES_DIR / Path(artifact["path"])
        else:
            maven_path = maven_to_path(library.get("name", ""))
            if maven_path is None:
                continue
            full_path = LIBRARIES_DIR / maven_path

        if full_path.exists():
            entries.append(str(full_path))

    client_jar = instance_dir / f"{version_data['id']}.jar"
    if client_jar.exists():
        entries.append(str(client_jar))
    return entries


def build_jvm_args(
    version_data: dict, instance_dir: Path, classpath: str, smoke_directory: Path | None = None
) -> list[str]:
    version_id = version_data["id"]
    replacements = {
        "${natives_directory}": str((smoke_directory or instance_dir) / NATIVES_DIR_NAME),
        "${launcher_name}": "create-biotech-test",
        "${launcher_version}": "1.0",
        "${classpath}": classpath,
        "${library_directory}": str(LIBRARIES_DIR),
        "${classpath_separator}": os.pathsep,
        "${version_name}": version_id,
        "${primary_jar_name}": f"{version_id}.jar",
    }

    args = ["-Xmx4G", "-Xms512M"]
    for entry in version_data.get("arguments", {}).get("jvm", []):
        if isinstance(entry, str):
            args.append(replace_tokens(entry, replacements))
        elif isinstance(entry, dict) and os_rule_allows(entry.get("rules", [])):
            value = entry.get("value", [])
            for item in value if isinstance(value, list) else [value]:
                args.append(replace_tokens(item, replacements))

    log4j_config = instance_dir / "log4j2.xml"
    if smoke_directory is None and log4j_config.exists():
        args.append(f"-Dlog4j.configurationFile={log4j_config}")
    args.extend(EXTRA_JVM_ARGS)
    return args


def build_game_args(
    version_data: dict, game_directory: Path, world: str, width: int, height: int
) -> list[str]:
    asset_index = version_data.get("assetIndex", {}).get("id", version_data.get("assets", "5"))
    replacements = {
        "${auth_player_name}": DEFAULT_USERNAME,
        "${version_name}": version_data["id"],
        "${game_directory}": str(game_directory),
        "${assets_root}": str(ASSETS_DIR),
        "${assets_index_name}": str(asset_index),
        # A new random UUID on every launch makes the same single-player owner look like a
        # different player to mod data keyed by UUID, even though level.dat restores their position.
        "${auth_uuid}": offline_player_uuid(DEFAULT_USERNAME),
        "${auth_access_token}": "0",
        "${clientid}": "0",
        "${auth_xuid}": "0",
        "${user_type}": "legacy",
        "${version_type}": "release",
        "${resolution_width}": str(width),
        "${resolution_height}": str(height),
        "${quickPlayPath}": "quickPlay/create_biotech.json",
        "${quickPlaySingleplayer}": world,
    }
    features = {
        "has_custom_resolution": True,
        "has_quick_plays_support": True,
        "is_quick_play_singleplayer": True,
        "is_quick_play_multiplayer": False,
        "is_quick_play_realms": False,
    }

    args: list[str] = []
    for entry in version_data.get("arguments", {}).get("game", []):
        if isinstance(entry, str):
            args.append(replace_tokens(entry, replacements))
        elif isinstance(entry, dict) and feature_rule_allows(entry.get("rules", []), features):
            value = entry.get("value", [])
            for item in value if isinstance(value, list) else [value]:
                args.append(replace_tokens(item, replacements))
    return args


def replace_tokens(value: str, replacements: dict[str, str]) -> str:
    for token, replacement in replacements.items():
        value = value.replace(token, replacement)
    return value


def newest_world(saves_dir: Path) -> str:
    worlds = [path for path in saves_dir.glob("*") if path.is_dir() and (path / "level.dat").exists()]
    if not worlds:
        raise FileNotFoundError(f"No worlds found under {saves_dir}")
    return max(worlds, key=lambda path: (path / "level.dat").stat().st_mtime).name


def run_build(offline: bool = True) -> None:
    env = os.environ.copy()
    env["JAVA_HOME"] = str(Path(find_java()).parent.parent)
    command = [str(PROJECT_ROOT / "gradlew.bat")]
    if offline:
        command.append("--offline")
    command.extend(("build", "syncQuickPlayMods"))
    subprocess.run(command, cwd=PROJECT_ROOT, env=env, check=True)


def file_sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def remove_stale_jar(path: Path) -> None:
    try:
        path.unlink()
    except PermissionError as error:
        raise RuntimeError(
            f"Cannot remove stale mod jar: {path}. Close the client using this instance "
            "and retry. Quick-play aborted."
        ) from error


def copy_verified_jar(source: Path, destination: Path) -> None:
    source_hash = file_sha256(source)
    if destination.is_file() and file_sha256(destination) == source_hash:
        print(f"[JAR][UNCHANGED] {destination} (SHA-256: {source_hash})")
        return

    # Publish only a complete archive; a failed replacement must never launch an old jar.
    staged_destination = destination.with_name(
        f".{destination.name}.{os.getpid()}.{uuid.uuid4().hex}.tmp"
    )
    try:
        shutil.copy2(source, staged_destination)
        if file_sha256(staged_destination) != source_hash:
            raise RuntimeError(f"Jar changed during copy: {source}. Quick-play aborted; retry the build.")
        os.replace(staged_destination, destination)
    except PermissionError as error:
        raise RuntimeError(
            f"Cannot update mod jar: {destination}. Close the client using this instance "
            "and retry. Quick-play aborted; the old jar will not be launched."
        ) from error
    finally:
        staged_destination.unlink(missing_ok=True)

    if file_sha256(destination) != source_hash:
        raise RuntimeError(f"Deployed jar does not match {source}: {destination}. Quick-play aborted.")
    print(f"[JAR][VERIFIED] {source} -> {destination} (SHA-256: {source_hash})")


def copy_runtime_mods(mods_dir: Path, props: dict[str, str]) -> None:
    minecraft_version = props.get("minecraft_version", "1.21.1")
    managed_prefixes = (
        f"create-{minecraft_version}-",
        f"vanillin-neoforge-{minecraft_version}-",
        f"jei-{minecraft_version}-neoforge-",
        f"ponderer-{minecraft_version}-neoforge-",
        f"pondererlib-{minecraft_version}-neoforge-",
        "RuntimeNeoForge-",
    )
    staged = list(QUICKPLAY_MODS_DIR.glob("*.jar"))
    if not staged:
        raise FileNotFoundError(f"Quick-play runtime mods not found under {QUICKPLAY_MODS_DIR}")

    staged_names = {source.name for source in staged}
    lib_name = f"pondererlib-{minecraft_version}-neoforge-{props['ponderer_lib_version']}.jar"
    if lib_name not in staged_names:
        raise FileNotFoundError(
            f"External Ponderer Lib not staged: {lib_name}. Run gradlew.bat syncQuickPlayMods first."
        )
    for existing in mods_dir.glob("*.jar"):
        if existing.name.startswith(managed_prefixes) and existing.name not in staged_names:
            remove_stale_jar(existing)
    for source in staged:
        copy_verified_jar(source, mods_dir / source.name)


def copy_mod_jar(mods_dir: Path) -> Path:
    props = read_gradle_properties()
    mod_id = props.get("mod_id", "create_biotech")
    jar_path = PROJECT_ROOT / "build" / "libs" / (
        f"{mod_id}-{props['minecraft_version']}-{props['mod_version']}.jar"
    )
    if not jar_path.is_file():
        raise FileNotFoundError(f"Built mod jar not found for the current project version: {jar_path}")

    mods_dir.mkdir(exist_ok=True)
    destination = mods_dir / jar_path.name
    for existing in mods_dir.glob(f"{mod_id}-*.jar"):
        if existing != destination:
            remove_stale_jar(existing)

    copy_verified_jar(jar_path, destination)
    copy_runtime_mods(mods_dir, props)
    return destination


def world_is_locked(path: Path) -> bool:
    import msvcrt

    try:
        handle = path.open("r+b")
    except FileNotFoundError:
        return False
    except OSError as error:
        if getattr(error, "winerror", None) in (32, 33):
            return True
        raise

    with handle:
        try:
            msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError as error:
            if error.errno in (errno.EACCES, errno.EAGAIN, errno.EDEADLK):
                return True
            raise
        msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)
    return False


def smoke_lock_reason(source: Path, world: str) -> str | None:
    from tools.quickplay_desktop import has_sharing_conflict

    if world_is_locked(source / "saves" / world / "session.lock"):
        return f"world '{world}' is in use"
    for log in ("latest.log", "debug.log"):
        if has_sharing_conflict(source / "logs" / log, check_writer=True):
            return f"instance log '{log}' is in use"
    for jar in (source / "mods").glob("*.jar"):
        if has_sharing_conflict(jar):
            return f"mod JAR '{jar.name}' is in use"
    return None


def require_unlinked(path: Path) -> None:
    info = path.lstat()
    if stat.S_ISLNK(info.st_mode) or getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT:
        raise RuntimeError(f"Cannot isolate a linked path: {path}")


def copy_smoke_input(source: Path, destination: Path, *, exclude=()) -> None:
    def ignore(directory, names):
        included = [name for name in names if name not in exclude]
        for name in included:
            require_unlinked(Path(directory) / name)
        return set(names) - set(included)

    require_unlinked(source)
    if source.is_dir():
        shutil.copytree(source, destination, ignore=ignore)
    else:
        shutil.copy2(source, destination)


def prepare_smoke_directory(source: Path, version_dir: Path, game_directory: Path, world: str) -> None:
    world_source = source / "saves" / world
    (game_directory / "saves").mkdir()
    for path in (source, world_source.parent):
        require_unlinked(path)
    copy_smoke_input(world_source, game_directory / "saves" / world, exclude=("session.lock",))

    mods_source = source / "mods"
    mods = game_directory / "mods"
    mods.mkdir()
    if mods_source.is_dir():
        require_unlinked(mods_source)
        for jar in mods_source.glob("*.jar"):
            if jar.is_file():
                copy_smoke_input(jar, mods / jar.name)

    for name in SMOKE_INSTANCE_FILES:
        if (source / name).exists():
            copy_smoke_input(source / name, game_directory / name)
    natives = version_dir / NATIVES_DIR_NAME
    if natives.exists():
        copy_smoke_input(natives, game_directory / NATIVES_DIR_NAME)
    else:
        (game_directory / NATIVES_DIR_NAME).mkdir()

    options_path = game_directory / "options.txt"
    options = options_path.read_bytes().splitlines(keepends=True) if options_path.exists() else []
    overrides = {b"pauseOnLostFocus": b"false", b"fullscreen": b"false", b"soundCategory_master": b"0.0"}
    options = [line for line in options if line.partition(b":")[0] not in overrides]
    if options and not options[-1].endswith((b"\r", b"\n")):
        options[-1] += b"\n"
    options.extend(key + b":" + value + b"\n" for key, value in overrides.items())
    options_path.write_bytes(b"".join(options))


def read_smoke_log(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8", errors="replace")
    except FileNotFoundError:
        return ""
    except PermissionError as error:
        if getattr(error, "winerror", None) in (32, 33):
            return ""
        raise


def entered_world(log_text: str) -> bool:
    return any(pattern.search(log_text) for pattern in SUCCESS_PATTERNS)


def quickplay_world_locked(log_text: str, world: str) -> bool:
    # Keep the warning and its stack together so unrelated errors cannot satisfy
    # this fallback. QuickPlay runs after client loading; WorldOpenFlows returns
    # to the title screen when it cannot acquire the world's session lock.
    for entry in re.split(r"(?=^\[)", log_text, flags=re.MULTILINE):
        header, _, stack = entry.partition("\n")
        failure = WORLD_ACCESS_FAILURE_PATTERN.search(header.rstrip("\r"))
        if (
            failure
            and failure.group(1) == world
            and WORLD_LOCK_PATTERN.search(stack)
            and "net.minecraft.util.DirectoryLock.create(" in stack
            and "net.minecraft.client.quickplay.QuickPlay.joinSingleplayerWorld(" in stack
        ):
            return True
    return False


def extract_error_excerpt(log_text: str, max_lines: int) -> str:
    lines = log_text.splitlines()
    if not lines:
        return "No log output was written during the smoke window."

    excerpt: list[str] = []
    index = 0
    blocks = 0
    while index < len(lines) and len(excerpt) < max_lines and blocks < 3:
        if not ERROR_PATTERN.search(lines[index]):
            index += 1
            continue

        start = max(0, index - 2)
        end = index + 1
        while end < len(lines) and end - index < 80:
            line = lines[end]
            if (
                line.startswith((" ", "\t"))
                or line.startswith(("Caused by:", "Suppressed:", "..."))
                or ERROR_PATTERN.search(line)
            ):
                end += 1
                continue
            break

        excerpt.extend(lines[start:end])
        excerpt.append("")
        blocks += 1
        index = end

    if excerpt:
        return "\n".join(excerpt[:max_lines])
    return "\n".join(lines[-max_lines:])


def build_launch_command(
    instance: str, world: str, width: int, height: int, smoke_directory: Path | None = None
) -> tuple[list[str], Path]:
    version_json = resolve_version_json(instance)
    instance_dir = version_json.parent
    game_directory = smoke_directory or resolve_game_directory(instance)
    version_data = json.loads(version_json.read_text(encoding="utf-8"))
    classpath = os.pathsep.join(build_classpath(version_data, instance_dir))
    return [
        find_java(),
        *build_jvm_args(version_data, instance_dir, classpath, smoke_directory),
        version_data["mainClass"],
        *build_game_args(version_data, game_directory, world, width, height),
    ], game_directory


def start_client(instance: str, world: str, width: int, height: int) -> tuple[subprocess.Popen, Path]:
    command, game_directory = build_launch_command(instance, world, width, height)
    process = subprocess.Popen(
        command,
        cwd=game_directory,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        creationflags=getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0) if os.name == "nt" else 0,
    )
    return process, game_directory


def launch(instance: str, world: str, width: int, height: int, dry_run: bool) -> None:
    command, game_directory = build_launch_command(instance, world, width, height)
    if dry_run:
        print(f"[DRY] {instance}")
        print(f"  game directory: {game_directory}")
        print(f"  world: {world}")
        print(f"  args: {len(command)}")
        return

    process, game_directory = start_client(instance, world, width, height)
    print(f"[LAUNCH] {instance}")
    print(f"  game directory: {game_directory}")
    print(f"  world: {world}")
    print(f"  pid: {process.pid}")


def smoke_client(
    args: argparse.Namespace, world: str, game_directory: Path, run_directory: Path
) -> bool:
    from tools.quickplay_desktop import WindowsSmokeDesktop

    command, _ = build_launch_command(args.instance, world, args.width, args.height, game_directory)
    timeout = args.smoke_timeout
    console_log = run_directory / "quickplay-launcher.log"
    game_log = game_directory / "logs" / "latest.log"
    print(f"[SMOKE] {args.instance}: waiting {timeout}s for world '{world}' (windowed and muted)")
    deadline = time.monotonic() + timeout
    desktop = WindowsSmokeDesktop(args.instance)
    process = None
    try:
        with console_log.open("wb") as output:
            process = desktop.launch(command, game_directory, output)
        print(f"[SMOKE][LAUNCH] {args.instance}: PID {process.pid}, game directory {game_directory}")
        print(f"[SMOKE][DESKTOP] {desktop.name}: background; no automatic switch")
        desktop.show_controls(process.pid)

        entered = locked = False
        while time.monotonic() < deadline:
            if desktop.input_error is not None:
                raise RuntimeError(f"Smoke input guard failed: {desktop.input_error}")
            log_text = read_smoke_log(game_log) or read_smoke_log(console_log)
            locked = quickplay_world_locked(log_text, world)
            entered = entered_world(log_text)
            if locked or entered or process.poll() is not None:
                break
            time.sleep(0.1)

        if entered and not locked and process.poll() is None:
            print(f"[SMOKE] World entry detected; waiting {POST_ENTRY_SETTLE_SECONDS:g}s before cleanup")
            time.sleep(POST_ENTRY_SETTLE_SECONDS)
            if desktop.input_error is not None:
                raise RuntimeError(f"Smoke input guard failed: {desktop.input_error}")
        exit_code = process.poll()
    finally:
        try:
            if process is not None:
                process.close()
                print(f"[SMOKE][CLEANUP] PID {process.pid}: process tree exited")
        finally:
            desktop.close()

    if locked:
        print(f"[SMOKE][SKIP] {args.instance}: world '{world}' is in use; treating as success")
        return True
    if entered and exit_code is None:
        print(f"[SMOKE][PASS] {args.instance}: entered world '{world}' within {timeout}s")
        return True

    if exit_code is not None:
        print(f"[SMOKE][FAIL] {args.instance}: client exited before smoke completed (code={exit_code})")
    else:
        print(f"[SMOKE][FAIL] {args.instance}: world entry timed out after {timeout}s")
    log_text = read_smoke_log(game_log) or read_smoke_log(console_log)
    print(extract_error_excerpt(log_text, args.smoke_log_lines))
    return False


def run_smoke(args: argparse.Namespace, source: Path, world: str) -> int:
    def skip_if_in_use() -> bool:
        reason = smoke_lock_reason(source, world)
        if reason:
            print(f"[SMOKE][SKIP] {args.instance}: {reason}; treating as success")
        return reason is not None

    if not args.dry_run:
        if os.name != "nt":
            raise RuntimeError("Background Quick Play requires a Win32 desktop")
        if skip_if_in_use():
            return 0

    print(f"[JAVA] {find_java()}")
    if not args.skip_build:
        print("[BUILD] gradlew build" if args.online_build else "[BUILD] gradlew --offline build")
        run_build(offline=not args.online_build)
    if args.dry_run:
        command, _ = build_launch_command(args.instance, world, args.width, args.height, SMOKE_RUNS_DIR)
        print(f"[SMOKE][DRY] {args.instance}: '{world}' from {source}, {len(command)} args")
        print(f"  private Win32 desktop; staged under {SMOKE_RUNS_DIR}; timeout {args.smoke_timeout}s")
        return 0
    if skip_if_in_use():
        return 0

    for path in (SMOKE_RUNS_DIR.parent.parent, SMOKE_RUNS_DIR.parent, SMOKE_RUNS_DIR):
        path.mkdir(exist_ok=True)
        require_unlinked(path)
    run_directory = Path(tempfile.mkdtemp(prefix="run-", dir=SMOKE_RUNS_DIR))
    print(f"[SMOKE][LOG] {run_directory}")
    with tempfile.TemporaryDirectory(prefix="game-", dir=run_directory) as temp_directory:
        game_directory = Path(temp_directory)
        version_dir = resolve_version_json(args.instance).parent
        try:
            prepare_smoke_directory(source, version_dir, game_directory, world)
        except OSError:
            if skip_if_in_use():
                return 0
            raise
        if not args.no_copy:
            try:
                print(f"[COPY] {copy_mod_jar(game_directory / 'mods')}")
            except RuntimeError as error:
                cause = error.__cause__
                if not isinstance(cause, PermissionError):
                    raise
                if skip_if_in_use():
                    return 0
                if getattr(cause, "winerror", None) in (32, 33):
                    print(f"[SMOKE][SKIP] {args.instance}: a mod JAR is locked during staging; treating as success")
                    return 0
                raise RuntimeError(f"Could not stage the mod JARs in {game_directory / 'mods'}: {cause}") from error
        if skip_if_in_use():
            return 0
        try:
            return 0 if smoke_client(args, world, game_directory, run_directory) else 1
        finally:
            logs = game_directory / "logs"
            if logs.is_dir():
                logs.rename(run_directory / "logs")


def main() -> int:
    parser = argparse.ArgumentParser(description="Build, copy, and quickplay the local NeoForge test instance.")
    parser.add_argument("--instance", default=DEFAULT_INSTANCE)
    parser.add_argument("--world", help="Save folder name under .minecraft/saves. Defaults to the newest world.")
    parser.add_argument("--skip-build", action="store_true")
    parser.add_argument("--online-build", action="store_true")
    parser.add_argument("--no-copy", action="store_true")
    parser.add_argument("--dry-run", action="store_true", help="Print the launch target without starting the client. Manual mode builds/copies as requested.")
    parser.add_argument("--smoke", action="store_true", help="Quickplay a private copy on a background Win32 desktop, check world entry, and clean up. Occupied instances count as success.")
    parser.add_argument("--smoke-timeout", type=int, default=DEFAULT_SMOKE_TIMEOUT)
    parser.add_argument("--smoke-log-lines", type=int, default=DEFAULT_SMOKE_LOG_LINES)
    parser.add_argument("--width", type=int, default=DEFAULT_WIDTH)
    parser.add_argument("--height", type=int, default=DEFAULT_HEIGHT)
    parser.add_argument(
        "--jvm-arg",
        action="append",
        default=[],
        metavar="ARG",
        help="Extra flag for the game JVM, repeatable. "
             "Example: --jvm-arg=-Dcreate_biotech.surgery.profile=true",
    )
    args = parser.parse_args()
    if args.smoke_timeout <= 0:
        parser.error("--smoke-timeout must be greater than 0")
    if args.smoke_log_lines <= 0:
        parser.error("--smoke-log-lines must be greater than 0")
    EXTRA_JVM_ARGS.extend(args.jvm_arg)

    if args.smoke:
        for flag, name in (("--instance", args.instance), ("--world", args.world)):
            if name is not None and (name in ("", ".", "..") or any(char in name for char in "/\\:")):
                parser.error(f"{flag} must be a directory name in smoke mode")

    game_directory = resolve_game_directory(args.instance)
    saves_dir = game_directory / "saves"
    mods_dir = game_directory / "mods"
    world = args.world or newest_world(saves_dir)
    if not (saves_dir / world / "level.dat").exists():
        raise FileNotFoundError(f"World not found: {saves_dir / world}")

    if args.smoke:
        try:
            return run_smoke(args, game_directory, world)
        except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
            print(f"[SMOKE][FAIL] {error}", file=sys.stderr)
            return 1
        except KeyboardInterrupt:
            print("[SMOKE][CANCELLED]", file=sys.stderr)
            return 130

    print(f"[JAVA] {find_java()}")

    if not args.skip_build:
        print("[BUILD] gradlew build" if args.online_build else "[BUILD] gradlew --offline build")
        run_build(offline=not args.online_build)

    if not args.no_copy:
        print(f"[COPY] {copy_mod_jar(mods_dir)}")

    launch(args.instance, world, args.width, args.height, args.dry_run)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
