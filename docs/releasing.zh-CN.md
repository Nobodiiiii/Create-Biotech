# Maven 依赖与 Minecraft 1.21.1 发布

当前分支使用 Minecraft 1.21.1、NeoForge 21.1.234、Java 21。依赖配置位于根目录的 `gradle.properties` 和 `build.gradle`；发布脚本需要 Python 3.11 或以上。

## Ponderer 依赖

参考 `D:\Files\ponderer\NeoForge\runtime\build.gradle`、`docs/PONDERER_LIB.md` 和 `.github/workflows/release-1.21.1.yml`。参考项目的自有 Maven publication 仍只暂存到本地，因此本项目使用已经公开的 Modrinth Maven：

| 用途 | 版本 | Maven 坐标 |
| --- | --- | --- |
| 编译及开发运行 Lib | 0.1.5，NeoForge 1.21.1 | `maven.modrinth:eAIbOexg:1hZR1Jwp` |
| 开发运行编辑器 | 1.12.0，NeoForge 1.21.1 | `maven.modrinth:the-ponderer:8UWz9exc` |

Lib 来自独立的 `ponderer-lib` 项目，编辑器来自 `the-ponderer`。版本 ID 固定具体的 NeoForge 文件。更新依赖时同时更新可读版本号、坐标和 Lib 的兼容范围。

无需复制 `libs/`、使用 `mavenLocal()` 或构建相邻仓库。开发运行同时加载 Lib 和编辑器；发布产物不携带编辑器。`syncQuickPlayMods` 将依赖暂存到 `build/quickplay/mods/`。`test.py` 只部署本模组，实例中的 Ponderer Lib 需单独更新。

## 两站产物

执行 `./gradlew build` 会将 `build/libs/` 中的普通 JAR 暂存到 `build/release/create_biotech-<mc>-<version>.jar`。两站上传同一文件，并将独立的 Ponderer Lib 标为必需依赖。

| 平台 | Ponderer Lib 项目 | 依赖类型 |
| --- | --- | --- |
| Modrinth | [ponderer-lib](https://modrinth.com/mod/ponderer-lib)（`eAIbOexg`） | `required` |
| CurseForge | [ponderer-lib](https://www.curseforge.com/minecraft/mc-mods/ponderer-lib)（`1808352`） | `requiredDependency` |

宿主元数据要求 `pondererlib` 版本在 `[0.1.5,0.2.0)` 内。Modrinth 发布元数据使用 Gradle 坐标中的项目 ID 和 NeoForge 文件版本 ID，固定到构建使用的 Lib 文件。

## 本地仅测试

```powershell
.\gradlew.bat build syncQuickPlayMods --console=plain
python publish.py --dry-run --skip-build --non-interactive
python publish.py --dry-run --skip-build --non-interactive --only-curseforge
python publish.py --dry-run --skip-build --non-interactive --only-modrinth
```

`--dry-run` 检查实际 JAR 的模组身份、版本和 Lib 必需依赖，并确认 JAR 未打包 Lib 或编辑器。它打印各站使用的文件及依赖关系，无需发布令牌。缺少产物或打包方式错误时返回非零退出码。`--skip-build` 使用已有的分发文件，也支持 CI 下载的产物。

## GitHub Actions

三个工作流文件同时保留在仓库默认分支 `main`，用于注册手动运行入口；实际发版时选择 `1.21.1` 分支。发布令牌配置在环境 `release-1.21.1` 中。

仅支持 `1.21.1` 分支的手动运行，无 push 或 tag 自动发布触发器：

- **全部发布**：构建、检查共享产物，再发布到两站。
- **发布 CurseForge**：复用同一工作流，只选择 CurseForge 上传任务。
- **发布 Modrinth**：复用同一工作流，只选择 Modrinth 上传任务。

三个入口的 `dry_run` 默认均为 `false`。手动运行会先构建并检查共享 JAR，将其保存到 `create-biotech-release-jars` 工件，再上传到所选平台。仅需验证时勾选 `dry_run`。上传任务从 `release-1.21.1` 环境读取对应令牌，下载共享工件后再次验证 JAR 并上传。

`version_type=auto` 根据 `mod_version` 中的 `alpha`/`beta` 判断，否则使用 release。也可明确选择类型。脚本从根目录的发布日志提取对应版本的说明，缺少该版本时读取 Git 提交说明，仍为空则终止。上传请求有超时，不自动重试创建版本。平台未确认返回有效文件 ID 时任务失败，重试前应检查平台是否已经接收文件。[发布日志](../CHANGELOG.md)

本地脚本也支持 `--version-type beta`、`--non-interactive` 和平台选择；真实上传使用环境变量，或本地可选的 `.env`，同名环境变量优先。
