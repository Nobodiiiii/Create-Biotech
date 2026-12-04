# MIT License
#
# Copyright (c) 2026 Nobodiiiii
#
# Permission is hereby granted, free of charge, to any person obtaining a copy
# of this software and associated documentation files (the "Software"), to deal
# in the Software without restriction, including without limitation the rights
# to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
# copies of the Software, and to permit persons to whom the Software is
# furnished to do so, subject to the following conditions:
#
# The above copyright notice and this permission notice shall be included in all
# copies or substantial portions of the Software.
#
# THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
# IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
# FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
# AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
# LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
# OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
# SOFTWARE.

"""Private Win32 desktop and process job used by Quick Play smoke runs.

The desktop, input guard and tray controls are adapted from Ponderer's test.py.
"""

from __future__ import annotations

import os
import subprocess
import threading
import time
from functools import cache
from pathlib import Path


@cache
def file_handle_functions():
    import ctypes as c
    from ctypes import wintypes as w

    kernel = c.WinDLL("kernel32", use_last_error=True)
    open_file = kernel.CreateFileW
    open_file.argtypes = (w.LPCWSTR, w.DWORD, w.DWORD, c.c_void_p, w.DWORD, w.DWORD, w.HANDLE)
    open_file.restype = w.HANDLE
    close_handle = kernel.CloseHandle
    close_handle.argtypes = (w.HANDLE,)
    close_handle.restype = w.BOOL
    return open_file, close_handle


def has_sharing_conflict(path: Path, *, check_writer: bool = False) -> bool:
    """Probe an existing log writer or a JAR's replace access without modifying the file."""
    import ctypes as c

    open_file, close_handle = file_handle_functions()
    if check_writer:
        # GENERIC_READ; FILE_SHARE_READ | FILE_SHARE_DELETE (deny active writers).
        access, sharing = 0x80000000, 0x0005
    else:
        # DELETE; FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE.
        access, sharing = 0x00010000, 0x0007
    handle = open_file(str(path), access, sharing, None, 3, 0, None)  # OPEN_EXISTING
    if handle != c.c_void_p(-1).value:
        close_handle(handle)
        return False
    error = c.get_last_error()
    if error in (2, 3):  # FILE_NOT_FOUND, PATH_NOT_FOUND
        return False
    if error in (32, 33):  # SHARING_VIOLATION, LOCK_VIOLATION
        return True
    raise c.WinError(error, f"{path}: {c.FormatError(error).strip()}")


class WindowsSmokeProcess:
    """A native child whose job also kills descendants if the launcher exits."""

    def __init__(self, api, handle, job, pid: int):
        self.api, self.handle, self.job, self.pid = api, handle, job, pid

    def poll(self) -> int | None:
        import ctypes
        from ctypes import wintypes as w

        status = self.api.WaitForSingleObject(self.handle, 0)
        if status == 0xFFFFFFFF:  # WAIT_FAILED
            raise ctypes.WinError(ctypes.get_last_error())
        if status == 258:  # WAIT_TIMEOUT
            return None
        code = w.DWORD()
        if not self.api.GetExitCodeProcess(self.handle, ctypes.byref(code)):
            raise ctypes.WinError(ctypes.get_last_error())
        return code.value

    def wait(self, timeout: float = 5) -> int:
        deadline = time.monotonic() + timeout
        while (code := self.poll()) is None:
            if time.monotonic() >= deadline:
                raise subprocess.TimeoutExpired(str(self.pid), timeout)
            time.sleep(0.05)
        return code

    def close(self) -> None:
        import ctypes as c
        from ctypes import wintypes as w

        class JobAccounting(c.Structure):
            _fields_ = [
                ("TotalUserTime", c.c_int64), ("TotalKernelTime", c.c_int64),
                ("ThisPeriodTotalUserTime", c.c_int64), ("ThisPeriodTotalKernelTime", c.c_int64),
                ("TotalPageFaultCount", w.DWORD), ("TotalProcesses", w.DWORD),
                ("ActiveProcesses", w.DWORD), ("TotalTerminatedProcesses", w.DWORD),
            ]

        if not self.job:
            return
        try:
            if not self.api.TerminateJobObject(self.job, 1):
                raise c.WinError(c.get_last_error())
            deadline = time.monotonic() + 5
            accounting = JobAccounting()
            while True:
                if not self.api.QueryInformationJobObject(
                    self.job, 1, c.byref(accounting), c.sizeof(accounting), None
                ):
                    raise c.WinError(c.get_last_error())
                if accounting.ActiveProcesses == 0:
                    break
                if time.monotonic() >= deadline:
                    raise RuntimeError(f"Smoke job still has {accounting.ActiveProcesses} active processes")
                time.sleep(0.05)
        finally:
            # KILL_ON_JOB_CLOSE also covers abrupt exit and child-only jobs.
            self.api.CloseHandle(self.job)
            self.job = None
            try:
                self.wait()
            finally:
                self.api.CloseHandle(self.handle)
                self.handle = None


class WindowsSmokeDesktop:
    """Smoke-only Win32 desktop, with a tray entry and a safe return control.

    Native desktops: https://learn.microsoft.com/windows/win32/winstation/desktops
    No SwitchDesktop call is made until the user clicks or presses the hotkey.
    """

    def __init__(self, label: str):
        import ctypes as c
        from ctypes import wintypes as w

        self.c, self.w = c, w
        self.user = c.WinDLL("user32", use_last_error=True)
        self.kernel = c.WinDLL("kernel32", use_last_error=True)
        self.shell = c.WinDLL("shell32", use_last_error=True)
        self.label = label
        self.name = f"CreateBiotechSmoke-{os.getpid()}-{time.monotonic_ns()}"
        self.home = self.desktop = None
        self.stopping = threading.Event()
        self.switch_lock = threading.Lock()
        self.threads: list[threading.Thread] = []
        self.windows: dict[str, int] = {}
        self.callbacks = []
        self.process_pid: int | None = None
        self.input_error: Exception | None = None
        self.input_wake = threading.Event()
        self.disabled_windows: set[int] = set()
        self.game_rects: dict[int, tuple[int, int, int, int]] = {}

        self.WndProc = c.WINFUNCTYPE(c.c_ssize_t, w.HWND, w.UINT, w.WPARAM, w.LPARAM)
        self.EnumWindowProc = c.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)

        class WindowClass(c.Structure):
            _fields_ = [("style", w.UINT), ("lpfnWndProc", self.WndProc),
                        ("cbClsExtra", c.c_int), ("cbWndExtra", c.c_int),
                        ("hInstance", w.HINSTANCE), ("hIcon", w.HICON),
                        ("hCursor", w.HANDLE), ("hbrBackground", w.HANDLE),
                        ("lpszMenuName", w.LPCWSTR), ("lpszClassName", w.LPCWSTR)]

        class NotifyIcon(c.Structure):
            _fields_ = [("cbSize", w.DWORD), ("hWnd", w.HWND), ("uID", w.UINT),
                        ("uFlags", w.UINT), ("uCallbackMessage", w.UINT),
                        ("hIcon", w.HICON), ("szTip", w.WCHAR * 128),
                        ("dwState", w.DWORD), ("dwStateMask", w.DWORD),
                        ("szInfo", w.WCHAR * 256), ("uVersion", w.UINT),
                        ("szInfoTitle", w.WCHAR * 64), ("dwInfoFlags", w.DWORD),
                        ("guidItem", c.c_byte * 16), ("hBalloonIcon", w.HICON)]

        class StartupInfo(c.Structure):
            _fields_ = [("cb", w.DWORD), ("lpReserved", w.LPWSTR),
                        ("lpDesktop", w.LPWSTR), ("lpTitle", w.LPWSTR),
                        *[(name, w.DWORD) for name in ("dwX", "dwY", "dwXSize", "dwYSize",
                            "dwXCountChars", "dwYCountChars", "dwFillAttribute", "dwFlags")],
                        ("wShowWindow", w.WORD), ("cbReserved2", w.WORD),
                        ("lpReserved2", c.c_void_p), ("hStdInput", w.HANDLE),
                        ("hStdOutput", w.HANDLE), ("hStdError", w.HANDLE)]

        class ProcessInfo(c.Structure):
            _fields_ = [("hProcess", w.HANDLE), ("hThread", w.HANDLE),
                        ("dwProcessId", w.DWORD), ("dwThreadId", w.DWORD)]

        class JobBasicLimits(c.Structure):
            _fields_ = [("PerProcessUserTimeLimit", c.c_int64), ("PerJobUserTimeLimit", c.c_int64),
                        ("LimitFlags", w.DWORD), ("MinimumWorkingSetSize", c.c_size_t),
                        ("MaximumWorkingSetSize", c.c_size_t), ("ActiveProcessLimit", w.DWORD),
                        ("Affinity", c.c_size_t), ("PriorityClass", w.DWORD),
                        ("SchedulingClass", w.DWORD)]

        class JobLimits(c.Structure):
            _fields_ = [("BasicLimitInformation", JobBasicLimits), ("IoInfo", c.c_uint64 * 6),
                        ("ProcessMemoryLimit", c.c_size_t), ("JobMemoryLimit", c.c_size_t),
                        ("PeakProcessMemoryUsed", c.c_size_t), ("PeakJobMemoryUsed", c.c_size_t)]

        self.WindowClass, self.NotifyIcon = WindowClass, NotifyIcon
        self.StartupInfo, self.ProcessInfo, self.JobLimits = StartupInfo, ProcessInfo, JobLimits

        def bind(dll, name, result, *args):
            fn = getattr(dll, name)
            fn.restype, fn.argtypes = result, args
            return fn

        u, k, s = self.user, self.kernel, self.shell
        bind(u, "OpenInputDesktop", w.HANDLE, w.DWORD, w.BOOL, w.DWORD)
        bind(u, "CreateDesktopW", w.HANDLE, w.LPCWSTR, c.c_void_p, c.c_void_p,
             w.DWORD, w.DWORD, c.c_void_p)
        bind(u, "CloseDesktop", w.BOOL, w.HANDLE)
        bind(u, "SwitchDesktop", w.BOOL, w.HANDLE)
        bind(u, "SetThreadDesktop", w.BOOL, w.HANDLE)
        bind(u, "GetUserObjectInformationW", w.BOOL, w.HANDLE, c.c_int,
             c.c_void_p, w.DWORD, c.POINTER(w.DWORD))
        bind(u, "RegisterClassW", w.WORD, c.POINTER(WindowClass))
        bind(u, "UnregisterClassW", w.BOOL, w.LPCWSTR, w.HINSTANCE)
        bind(u, "CreateWindowExW", w.HWND, w.DWORD, w.LPCWSTR, w.LPCWSTR, w.DWORD,
             c.c_int, c.c_int, c.c_int, c.c_int, w.HWND, w.HMENU, w.HINSTANCE, c.c_void_p)
        bind(u, "DefWindowProcW", c.c_ssize_t, w.HWND, w.UINT, w.WPARAM, w.LPARAM)
        bind(u, "DestroyWindow", w.BOOL, w.HWND)
        bind(u, "PostMessageW", w.BOOL, w.HWND, w.UINT, w.WPARAM, w.LPARAM)
        bind(u, "PostQuitMessage", None, c.c_int)
        bind(u, "GetMessageW", c.c_int, c.POINTER(w.MSG), w.HWND, w.UINT, w.UINT)
        bind(u, "TranslateMessage", w.BOOL, c.POINTER(w.MSG))
        bind(u, "DispatchMessageW", c.c_ssize_t, c.POINTER(w.MSG))
        bind(u, "LoadIconW", w.HICON, w.HINSTANCE, c.c_void_p)
        bind(u, "LoadCursorW", w.HANDLE, w.HINSTANCE, c.c_void_p)
        bind(u, "RegisterHotKey", w.BOOL, w.HWND, c.c_int, w.UINT, w.UINT)
        bind(u, "UnregisterHotKey", w.BOOL, w.HWND, c.c_int)
        bind(u, "RegisterWindowMessageW", w.UINT, w.LPCWSTR)
        bind(u, "EnumDesktopWindows", w.BOOL, w.HANDLE, self.EnumWindowProc, w.LPARAM)
        bind(u, "GetWindowThreadProcessId", w.DWORD, w.HWND, c.POINTER(w.DWORD))
        bind(u, "GetForegroundWindow", w.HWND)
        bind(u, "GetClientRect", w.BOOL, w.HWND, c.POINTER(w.RECT))
        bind(u, "ClientToScreen", w.BOOL, w.HWND, c.POINTER(w.POINT))
        bind(u, "GetSystemMetrics", c.c_int, c.c_int)
        bind(u, "IsWindowEnabled", w.BOOL, w.HWND)
        bind(u, "EnableWindow", w.BOOL, w.HWND, w.BOOL)
        bind(u, "GetClipCursor", w.BOOL, c.POINTER(w.RECT))
        bind(u, "ClipCursor", w.BOOL, c.POINTER(w.RECT))
        bind(u, "SetThreadDpiAwarenessContext", w.HANDLE, w.HANDLE)
        bind(s, "Shell_NotifyIconW", w.BOOL, w.DWORD, c.POINTER(NotifyIcon))
        bind(k, "GetModuleHandleW", w.HINSTANCE, w.LPCWSTR)
        bind(k, "GetCurrentProcess", w.HANDLE)
        bind(k, "DuplicateHandle", w.BOOL, w.HANDLE, w.HANDLE, w.HANDLE,
             c.POINTER(w.HANDLE), w.DWORD, w.BOOL, w.DWORD)
        bind(k, "CloseHandle", w.BOOL, w.HANDLE)
        bind(k, "CreateProcessW", w.BOOL, w.LPCWSTR, w.LPWSTR, c.c_void_p,
             c.c_void_p, w.BOOL, w.DWORD, c.c_void_p, w.LPCWSTR,
             c.POINTER(StartupInfo), c.POINTER(ProcessInfo))
        bind(k, "CreateJobObjectW", w.HANDLE, c.c_void_p, w.LPCWSTR)
        bind(k, "SetInformationJobObject", w.BOOL, w.HANDLE, c.c_int, c.c_void_p, w.DWORD)
        bind(k, "AssignProcessToJobObject", w.BOOL, w.HANDLE, w.HANDLE)
        bind(k, "TerminateJobObject", w.BOOL, w.HANDLE, w.UINT)
        bind(k, "QueryInformationJobObject", w.BOOL, w.HANDLE, c.c_int,
             c.c_void_p, w.DWORD, c.POINTER(w.DWORD))
        bind(k, "ResumeThread", w.DWORD, w.HANDLE)
        bind(k, "TerminateProcess", w.BOOL, w.HANDLE, w.UINT)
        bind(k, "WaitForSingleObject", w.DWORD, w.HANDLE, w.DWORD)
        bind(k, "GetExitCodeProcess", w.BOOL, w.HANDLE, c.POINTER(w.DWORD))

        try:
            self.home = self.checked(u.OpenInputDesktop(0, False, 0x0103))
            self.desktop = self.checked(u.CreateDesktopW(self.name, None, None, 0, 0x01FF, None))
        except BaseException:
            self.close()
            raise

    def checked(self, value):
        if not value:
            raise self.c.WinError(self.c.get_last_error())
        return value

    def desktop_name(self, handle) -> str:
        buffer = self.c.create_unicode_buffer(256)
        needed = self.w.DWORD()
        self.checked(self.user.GetUserObjectInformationW(
            handle, 2, buffer, self.c.sizeof(buffer), self.c.byref(needed)))  # UOI_NAME
        return buffer.value

    def viewing_smoke(self) -> bool:
        current = self.user.OpenInputDesktop(0, False, 0x0001)
        if not current:  # For example, the workstation is locked; do not switch it.
            return False
        try:
            return self.desktop_name(current) == self.name
        finally:
            self.user.CloseDesktop(current)

    def switch(self, show_smoke: bool) -> None:
        with self.switch_lock:
            if self.stopping.is_set():
                return
            if not self.user.SwitchDesktop(self.desktop if show_smoke else self.home):
                print(f"[SMOKE][WINDOW] Desktop switch failed: {self.c.WinError(self.c.get_last_error())}")
            elif not show_smoke:
                self.release_mouse_clip()
            self.input_wake.set()

    def release_mouse_clip(self) -> None:
        # ClipCursor is shared by the window station, not isolated by a private
        # desktop. Only release a rectangle belonging to this smoke's windows;
        # never repeatedly clear another foreground application's mouse grab.
        # https://learn.microsoft.com/windows/win32/api/winuser/nf-winuser-clipcursor
        u, c, w = self.user, self.c, self.w
        previous_dpi = u.SetThreadDpiAwarenessContext(w.HANDLE(-4))  # PER_MONITOR_AWARE_V2
        try:
            rect = w.RECT()
            if u.GetClipCursor(c.byref(rect)):
                clip = (rect.left, rect.top, rect.right, rect.bottom)
                if clip in tuple(self.game_rects.values()):
                    foreground = u.GetForegroundWindow()
                    pid = w.DWORD()
                    u.GetWindowThreadProcessId(foreground, c.byref(pid))
                    if pid.value != self.process_pid and self.client_clip_rect(foreground) == clip:
                        # Another visible game can legitimately clip to the
                        # same-sized client area; preserve its input ownership.
                        return
                    self.checked(u.ClipCursor(None))
                    print(f"[SMOKE][INPUT] Released smoke mouse clip: {clip}")
        finally:
            if previous_dpi:
                u.SetThreadDpiAwarenessContext(previous_dpi)

    def client_clip_rect(self, hwnd) -> tuple[int, int, int, int] | None:
        u, c, w = self.user, self.c, self.w
        rect = w.RECT()
        if not u.GetClientRect(hwnd, c.byref(rect)):
            return None
        start, end = w.POINT(rect.left, rect.top), w.POINT(rect.right, rect.bottom)
        if not u.ClientToScreen(hwnd, c.byref(start)) or not u.ClientToScreen(hwnd, c.byref(end)):
            return None
        x, y, width, height = (u.GetSystemMetrics(n) for n in (76, 77, 78, 79))
        return (max(start.x, x), max(start.y, y), min(end.x, x + width), min(end.y, y + height))

    def guard_input(self, ready: threading.Event) -> None:
        """Keep inactive smoke windows from owning focus/capture in their desktop."""
        u, c, w = self.user, self.c, self.w
        previous_dpi = None
        try:
            self.checked(u.SetThreadDesktop(self.desktop))
            previous_dpi = u.SetThreadDpiAwarenessContext(w.HANDLE(-4))
            ready.set()
            while not self.stopping.is_set():
                owned = []

                @self.EnumWindowProc
                def collect(hwnd, _):
                    pid = w.DWORD()
                    u.GetWindowThreadProcessId(hwnd, c.byref(pid))
                    if pid.value == self.process_pid:
                        owned.append(hwnd)
                    return True

                c.set_last_error(0)
                enumerated = u.EnumDesktopWindows(self.desktop, collect, 0)
                if not enumerated and c.get_last_error():
                    raise c.WinError(c.get_last_error())
                # A new desktop can return zero with no error before Java has
                # created its first window; that is an empty enumeration.
                interactive = self.viewing_smoke()
                for hwnd in owned:
                    bounds = self.client_clip_rect(hwnd)
                    x, y, width, height = (u.GetSystemMetrics(n) for n in (76, 77, 78, 79))
                    # A full-screen rectangle imposes no restriction.
                    if (bounds is not None and bounds[0] < bounds[2] and bounds[1] < bounds[3]
                            and bounds != (x, y, x + width, y + height)):
                        self.game_rects[hwnd] = bounds
                    if interactive:
                        if hwnd in self.disabled_windows:
                            u.EnableWindow(hwnd, True)
                            self.disabled_windows.discard(hwnd)
                    elif u.IsWindowEnabled(hwnd):
                        # Disabling removes native focus and prevents GLFW from
                        # reacquiring it while Minecraft enters the world. This
                        # leaves rendering and the unpaused world running.
                        u.EnableWindow(hwnd, False)
                        self.disabled_windows.add(hwnd)
                        # Also clear GLFW's remembered disabled-cursor state.
                        u.PostMessageW(hwnd, 0x0008, 0, 0)  # WM_KILLFOCUS
                        print(f"[SMOKE][INPUT] Background input disabled: PID {self.process_pid}, HWND {hwnd}")
                if not interactive:
                    self.release_mouse_clip()
                self.input_wake.wait(0.05)
                self.input_wake.clear()
        except Exception as exc:
            self.input_error = exc
        finally:
            if previous_dpi:
                u.SetThreadDpiAwarenessContext(previous_dpi)
            ready.set()

    def show_controls(self, pid: int) -> None:
        # A private desktop has no Explorer/tray. Always create a return button
        # there before enabling the tray entry on the user's original desktop.
        for role in ("return", "tray"):
            ready = threading.Event()
            errors = []
            thread = threading.Thread(target=self.control_loop, args=(role, pid, ready, errors),
                                      name=f"smoke-{role}", daemon=True)
            self.threads.append(thread)
            thread.start()
            if not ready.wait(5):
                raise RuntimeError(f"Timed out creating smoke {role} control")
            if errors:
                if role == "return":
                    raise RuntimeError(f"Cannot create smoke return control: {errors[0]}")
                print(f"[SMOKE][TRAY] Unavailable; continuing silently: {errors[0]}")

    def control_loop(self, role: str, pid: int, ready: threading.Event, errors: list) -> None:
        c, w, u = self.c, self.w, self.user
        hwnd = None
        registered = hotkey = icon_added = False
        instance = self.kernel.GetModuleHandleW(None)
        class_name = f"{self.name}-{role}"
        icon = self.NotifyIcon()
        taskbar_created = u.RegisterWindowMessageW("TaskbarCreated")

        def wndproc(window, message, wp, lp):
            try:
                if message == 0x8001 and (lp & 0xFFFF) in (0x0202, 0x0400, 0x0401):
                    self.switch(True)  # Tray click / keyboard activation.
                elif message == 0x0312:  # WM_HOTKEY: Ctrl+Alt+F10 returns to work.
                    self.switch(False)
                elif message == 0x0111 and (wp & 0xFFFF) == 1:  # Return button.
                    self.switch(False)
                elif message == 0x0010:  # Closing the return panel returns too.
                    if not self.stopping.is_set():
                        self.switch(False)
                    else:
                        u.DestroyWindow(window)
                elif message == 0x0002:
                    u.PostQuitMessage(0)
                elif message == taskbar_created and role == "tray":
                    self.shell.Shell_NotifyIconW(0, c.byref(icon))
                else:
                    return u.DefWindowProcW(window, message, wp, lp)
            except Exception as exc:
                print(f"[SMOKE][WINDOW] {exc}")
            return 0

        callback = self.WndProc(wndproc)
        self.callbacks.append(callback)  # Keep native callbacks alive through window destruction.
        try:
            self.checked(u.SetThreadDesktop(self.home if role == "tray" else self.desktop))
            window_class = self.WindowClass()
            window_class.lpfnWndProc = callback
            window_class.hInstance = instance
            window_class.hIcon = u.LoadIconW(None, 32512)  # Shared application icon.
            window_class.hCursor = u.LoadCursorW(None, 32512)
            window_class.hbrBackground = 16  # COLOR_BTNFACE + 1
            window_class.lpszClassName = class_name
            self.checked(u.RegisterClassW(c.byref(window_class)))
            registered = True
            # Return panel stays above the game without activating it. The tray
            # owner is invisible and never takes focus on the original desktop.
            hwnd = self.checked(u.CreateWindowExW(
                0x08000088 if role == "return" else 0x80, class_name, "Create: Biotech smoke",
                0x90800000 if role == "return" else 0, 16, 16, 440, 44,
                None, None, instance, None))
            self.windows[role] = hwnd
            if role == "return":
                self.checked(u.CreateWindowExW(0, "BUTTON",
                    "返回工作桌面 / Return (Ctrl+Alt+F10)", 0x50000000,
                    0, 0, 438, 42, hwnd, 1, instance, None))
            else:
                icon.cbSize, icon.hWnd, icon.uID = c.sizeof(icon), hwnd, 1
                icon.uFlags, icon.uCallbackMessage = 7, 0x8001  # MESSAGE | ICON | TIP
                icon.hIcon = window_class.hIcon
                icon.szTip = f"Create: Biotech smoke: {self.label} (PID {pid}) — 点击查看；Ctrl+Alt+F10 返回"[:127]
                self.checked(self.shell.Shell_NotifyIconW(0, c.byref(icon)))  # NIM_ADD
                icon_added = True
                print(f"[SMOKE][TRAY] {self.label}: click to view; return button / Ctrl+Alt+F10 to go back")
            if role == "return":
                hotkey = bool(u.RegisterHotKey(hwnd, 1, 0x4003, 0x79))  # NOREPEAT | CTRL | ALT, F10
                if not hotkey:
                    print("[SMOKE][WINDOW] Ctrl+Alt+F10 unavailable; return button remains available")
            ready.set()
            message = w.MSG()
            while not self.stopping.is_set():
                result = u.GetMessageW(c.byref(message), None, 0, 0)
                if result == -1:
                    raise c.WinError(c.get_last_error())
                if result == 0:
                    break
                u.TranslateMessage(c.byref(message))
                u.DispatchMessageW(c.byref(message))
        except Exception as exc:
            errors.append(exc)
        finally:
            if icon_added:
                self.shell.Shell_NotifyIconW(2, c.byref(icon))  # NIM_DELETE
            if hotkey:
                u.UnregisterHotKey(hwnd, 1)
            if hwnd:
                u.DestroyWindow(hwnd)
                self.windows.pop(role, None)
            if registered:
                u.UnregisterClassW(class_name, instance)
            ready.set()

    def launch(self, command: list[str], instance: Path, output) -> WindowsSmokeProcess:
        import msvcrt

        c, w, k = self.c, self.w, self.kernel
        handles = []
        info = self.ProcessInfo()
        job = self.checked(k.CreateJobObjectW(None, None))
        try:
            limits = self.JobLimits()
            limits.BasicLimitInformation.LimitFlags = 0x2000  # JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE
            self.checked(k.SetInformationJobObject(job, 9, c.byref(limits), c.sizeof(limits)))

            def duplicate(file):
                handle = w.HANDLE()
                current = k.GetCurrentProcess()
                self.checked(k.DuplicateHandle(current, msvcrt.get_osfhandle(file.fileno()),
                                               current, c.byref(handle), 0, True, 2))
                handles.append(handle)
                return handle.value

            startup = self.StartupInfo()
            startup.cb, startup.lpDesktop, startup.dwFlags = c.sizeof(startup), self.name, 0x0100
            with open(os.devnull, "rb") as null_input:
                startup.hStdInput = duplicate(null_input)
            startup.hStdOutput = startup.hStdError = duplicate(output)
            # Suspended creation allows job assignment before any child can escape.
            flags = subprocess.CREATE_NO_WINDOW | subprocess.CREATE_NEW_PROCESS_GROUP | 0x0004
            self.checked(k.CreateProcessW(command[0], c.create_unicode_buffer(subprocess.list2cmdline(command)),
                None, None, True, flags, None, str(instance), c.byref(startup), c.byref(info)))
            self.checked(k.AssignProcessToJobObject(job, info.hProcess))
            # Start before Java can create or focus an early/game window.
            self.process_pid = info.dwProcessId
            ready = threading.Event()
            guard = threading.Thread(target=self.guard_input, args=(ready,),
                                     name="smoke-input", daemon=True)
            self.threads.append(guard)
            guard.start()
            if not ready.wait(5):
                raise RuntimeError("Timed out starting smoke input guard")
            if self.input_error is not None:
                raise RuntimeError(f"Cannot guard smoke input: {self.input_error}")
            if k.ResumeThread(info.hThread) == 0xFFFFFFFF:
                raise c.WinError(c.get_last_error())
            process = WindowsSmokeProcess(k, info.hProcess, job, info.dwProcessId)
            info.hProcess = job = None  # Ownership transferred to process.
            return process
        finally:
            if info.hProcess:
                k.TerminateProcess(info.hProcess, 1)
                k.WaitForSingleObject(info.hProcess, 5000)
                k.CloseHandle(info.hProcess)
            if info.hThread:
                k.CloseHandle(info.hThread)
            if job:
                k.CloseHandle(job)
            for handle in handles:
                k.CloseHandle(handle)

    def close(self) -> None:
        try:
            # Serialize shutdown with tray callbacks so a late click cannot
            # switch into a desktop after its return controls have been removed.
            with self.switch_lock:
                self.stopping.set()
                self.input_wake.set()
                if self.desktop and self.home and self.viewing_smoke():
                    self.checked(self.user.SwitchDesktop(self.home))
                self.release_mouse_clip()
        finally:
            for hwnd in list(self.windows.values()):
                self.user.PostMessageW(hwnd, 0x0010, 0, 0)
            for thread in self.threads:
                thread.join(timeout=5)
            for handle in (self.desktop, self.home):
                if handle:
                    self.user.CloseDesktop(handle)
            self.desktop = self.home = None
