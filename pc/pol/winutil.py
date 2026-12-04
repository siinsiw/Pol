"""Windows helpers: DPAPI, text/image clipboard, theme/dark titlebar, privacy state,
media pause, autostart, Start Menu shortcut, Named Pipe single-instance, global hotkeys.
"""
import ctypes
import io
import json
import logging
import os
import subprocess
import sys
import threading
import winreg
from ctypes import wintypes

from PIL import Image

from . import APP_NAME, AUMID

log = logging.getLogger("pol.winutil")

crypt32 = ctypes.windll.crypt32
kernel32 = ctypes.windll.kernel32
user32 = ctypes.windll.user32
shell32 = ctypes.windll.shell32
dwmapi = ctypes.windll.dwmapi

kernel32.LocalFree.argtypes = [ctypes.c_void_p]
kernel32.GlobalAlloc.restype = ctypes.c_void_p
kernel32.GlobalAlloc.argtypes = [wintypes.UINT, ctypes.c_size_t]
kernel32.GlobalLock.restype = ctypes.c_void_p
kernel32.GlobalLock.argtypes = [ctypes.c_void_p]
kernel32.GlobalUnlock.argtypes = [ctypes.c_void_p]
kernel32.GlobalFree.argtypes = [ctypes.c_void_p]
kernel32.GlobalSize.restype = ctypes.c_size_t
kernel32.GlobalSize.argtypes = [ctypes.c_void_p]

user32.SetClipboardData.argtypes = [wintypes.UINT, ctypes.c_void_p]
user32.SetClipboardData.restype = ctypes.c_void_p
user32.GetClipboardData.argtypes = [wintypes.UINT]
user32.GetClipboardData.restype = ctypes.c_void_p
user32.OpenClipboard.argtypes = [wintypes.HWND]
user32.IsClipboardFormatAvailable.argtypes = [wintypes.UINT]
user32.IsClipboardFormatAvailable.restype = wintypes.BOOL
user32.GetClipboardSequenceNumber.restype = wintypes.DWORD
user32.FindWindowW.argtypes = [wintypes.LPCWSTR, wintypes.LPCWSTR]
user32.FindWindowW.restype = wintypes.HWND

CF_UNICODETEXT = 13
CF_DIB = 8
GMEM_MOVEABLE = 0x0002


class _Blob(ctypes.Structure):
    _fields_ = [("cbData", wintypes.DWORD), ("pbData", ctypes.POINTER(ctypes.c_char))]


def _dpapi(func, data: bytes) -> bytes:
    buf = ctypes.create_string_buffer(data, len(data))
    src = _Blob(len(data), ctypes.cast(buf, ctypes.POINTER(ctypes.c_char)))
    out = _Blob()
    if not func(ctypes.byref(src), None, None, None, None, 0, ctypes.byref(out)):
        raise OSError("DPAPI call failed")
    try:
        return ctypes.string_at(out.pbData, out.cbData)
    finally:
        kernel32.LocalFree(ctypes.cast(out.pbData, ctypes.c_void_p))


def protect(data: bytes) -> bytes:
    """Encrypt for the current Windows user (the key never leaves this account)."""
    return _dpapi(crypt32.CryptProtectData, data)


def unprotect(data: bytes) -> bytes:
    return _dpapi(crypt32.CryptUnprotectData, data)


# ------------------------------------------------------------------ clipboard

def _open_clipboard() -> bool:
    for _ in range(6):
        if user32.OpenClipboard(None):
            return True
        kernel32.Sleep(25)
    return False


def clipboard_seq() -> int:
    try:
        return int(user32.GetClipboardSequenceNumber())
    except Exception:
        return 0


def set_clipboard(text: str) -> bool:
    data = (text + "\0").encode("utf-16-le")
    if not _open_clipboard():
        return False
    try:
        user32.EmptyClipboard()
        handle = kernel32.GlobalAlloc(GMEM_MOVEABLE, len(data))
        if not handle:
            return False
        ptr = kernel32.GlobalLock(handle)
        ctypes.memmove(ptr, data, len(data))
        kernel32.GlobalUnlock(handle)
        if not user32.SetClipboardData(CF_UNICODETEXT, handle):
            kernel32.GlobalFree(handle)
            return False
        return True
    finally:
        user32.CloseClipboard()


def get_clipboard() -> str:
    if not user32.IsClipboardFormatAvailable(CF_UNICODETEXT):
        return ""
    if not _open_clipboard():
        return ""
    try:
        handle = user32.GetClipboardData(CF_UNICODETEXT)
        if not handle:
            return ""
        ptr = kernel32.GlobalLock(handle)
        if not ptr:
            return ""
        try:
            size = kernel32.GlobalSize(handle)
            raw = ctypes.string_at(ptr, size)
            text = raw.decode("utf-16-le", errors="ignore")
            nul = text.find("\0")
            return text[:nul] if nul >= 0 else text
        finally:
            kernel32.GlobalUnlock(handle)
    finally:
        user32.CloseClipboard()


def set_clipboard_image(image_bytes: bytes) -> bool:
    """Place PNG/JPEG bytes onto the Windows clipboard as a DIB image."""
    try:
        img = Image.open(io.BytesIO(image_bytes)).convert("RGB")
        buf = io.BytesIO()
        img.save(buf, "BMP")
        dib = buf.getvalue()[14:]  # strip 14-byte BITMAPFILEHEADER
    except Exception:
        return False
    if not _open_clipboard():
        return False
    try:
        user32.EmptyClipboard()
        handle = kernel32.GlobalAlloc(GMEM_MOVEABLE, len(dib))
        if not handle:
            return False
        ptr = kernel32.GlobalLock(handle)
        ctypes.memmove(ptr, dib, len(dib))
        kernel32.GlobalUnlock(handle)
        if not user32.SetClipboardData(CF_DIB, handle):
            kernel32.GlobalFree(handle)
            return False
        return True
    finally:
        user32.CloseClipboard()


def get_clipboard_image():
    """Return PNG bytes if the Windows clipboard currently holds an image (e.g. Win+Shift+S)."""
    try:
        from PIL import ImageGrab
        grabbed = ImageGrab.grabclipboard()
        if isinstance(grabbed, Image.Image):
            buf = io.BytesIO()
            grabbed.save(buf, format="PNG")
            return buf.getvalue()
        if isinstance(grabbed, list) and grabbed:
            first = str(grabbed[0])
            if os.path.isfile(first) and first.lower().endswith((".png", ".jpg", ".jpeg", ".webp", ".bmp")):
                with open(first, "rb") as fh:
                    return fh.read()
    except Exception:
        pass
    return None


def find_scrcpy() -> str:
    import shutil
    return shutil.which("scrcpy") or ""


def launch_scrcpy() -> bool:
    exe = find_scrcpy()
    if not exe:
        return False
    try:
        flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
        subprocess.Popen([exe, "--window-title", "Pol Mirror"], creationflags=flags)
        return True
    except Exception:
        return False


# ----------------------------------------------------------- theme & titlebar

def is_dark_mode() -> bool:
    """True when Windows Apps are set to Dark mode."""
    try:
        key_path = r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize"
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, key_path) as key:
            val, _ = winreg.QueryValueEx(key, "AppsUseLightTheme")
            return int(val) == 0
    except OSError:
        return False


def apply_titlebar_theme(title: str, dark: bool = None) -> bool:
    """Apply native Windows 10/11 dark or light title bar to the Pol window."""
    if dark is None:
        dark = is_dark_mode()
    try:
        hwnd = user32.FindWindowW(None, title)
        if not hwnd:
            return False
        val = ctypes.c_int(1 if dark else 0)
        # 20 = DWMWA_USE_IMMUTABLE_DARK_MODE (Win10 20H1+ / Win11), 19 = older Win10
        for attr in (20, 19):
            res = dwmapi.DwmSetWindowAttribute(hwnd, attr, ctypes.byref(val), ctypes.sizeof(val))
            if res == 0:
                return True
    except Exception:
        pass
    return False


# ------------------------------------------------------- privacy & media ctrl

def is_workstation_locked() -> bool:
    """True if Windows desktop is currently locked (Win+L / screensaver)."""
    try:
        DESKTOP_SWITCHDESKTOP = 0x0100
        hdesk = user32.OpenInputDesktop(0, False, DESKTOP_SWITCHDESKTOP)
        if not hdesk:
            return True
        user32.CloseDesktop(hdesk)
        return False
    except Exception:
        return False


def is_fullscreen_or_busy() -> bool:
    """True when user is presenting, gaming fullscreen, or in Windows quiet/busy state."""
    try:
        state = ctypes.c_int(0)
        # QUNS_NOT_PRESENT=1, QUNS_BUSY=2, QUNS_RUNNING_D3D_FULL_SCREEN=3, QUNS_PRESENTATION_MODE=4
        hr = shell32.SHQueryUserNotificationState(ctypes.byref(state))
        if hr == 0:
            return state.value in (1, 2, 3, 4)
    except Exception:
        pass
    return False


def is_private_session() -> bool:
    return is_workstation_locked() or is_fullscreen_or_busy()


def pause_system_media() -> bool:
    """Pause currently playing Windows media (Spotify, Chrome, VLC, etc.) via VK_MEDIA_PLAY_PAUSE
    only when a media session is detected or safely via WinRT if available."""
    try:
        # Try WinRT GlobalSystemMediaTransportControls first so we ONLY pause if actively playing!
        import asyncio
        from winrt.windows.media.control import (
            GlobalSystemMediaTransportControlsSessionManager as GSMTC,
            GlobalSystemMediaTransportControlsSessionPlaybackStatus as Status,
        )

        async def _pause_playing():
            mgr = await GSMTC.request_async()
            paused_any = False
            for sess in mgr.get_sessions():
                info = sess.get_playback_info()
                if info and info.playback_status == Status.PLAYING:
                    await sess.try_pause_async()
                    paused_any = True
            return paused_any

        loop = asyncio.new_event_loop()
        try:
            return loop.run_until_complete(_pause_playing())
        finally:
            loop.close()
    except Exception:
        pass
    return False


def open_path(path: str) -> None:
    try:
        os.startfile(path)
    except Exception:
        pass


def reveal_in_explorer(path: str) -> None:
    try:
        subprocess.Popen(["explorer", "/select,", os.path.normpath(path)])
    except Exception:
        open_path(os.path.dirname(path))


# ------------------------------------------------------- autostart & shortcut

_RUN_KEY = r"Software\Microsoft\Windows\CurrentVersion\Run"


def _launch_parts():
    """Executable and arguments that launch Pol (supports frozen PyInstaller exe and Python script)."""
    if getattr(sys, "frozen", False):
        return sys.executable, ""
    exe = sys.executable
    if exe.lower().endswith("python.exe"):
        windowless = exe[:-10] + "pythonw.exe"
        if os.path.exists(windowless):
            exe = windowless
    script = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "pol.pyw"))
    return exe, script


def _launch_command() -> str:
    exe, script = _launch_parts()
    if script:
        return f'"{exe}" "{script}" --tray'
    return f'"{exe}" --tray'


def autostart_enabled() -> bool:
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, _RUN_KEY) as key:
            winreg.QueryValueEx(key, APP_NAME)
            return True
    except OSError:
        return False


def set_autostart(enabled: bool) -> None:
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, _RUN_KEY, 0, winreg.KEY_SET_VALUE) as key:
        if enabled:
            winreg.SetValueEx(key, APP_NAME, 0, winreg.REG_SZ, _launch_command())
        else:
            try:
                winreg.DeleteValue(key, APP_NAME)
            except OSError:
                pass


def register_toast_identity(display_name: str) -> None:
    path = rf"Software\Classes\AppUserModelId\{AUMID}"
    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, path) as key:
        winreg.SetValueEx(key, "DisplayName", 0, winreg.REG_SZ, display_name)
        winreg.SetValueEx(key, "ShowInSettings", 0, winreg.REG_DWORD, 1)
        try:
            winreg.DeleteValue(key, "IconUri")
        except OSError:
            pass
    try:
        shell32.SetCurrentProcessExplicitAppUserModelID(AUMID)
    except Exception:
        pass


def ensure_start_shortcut(icon_path: str) -> bool:
    done = []

    def work():
        import pythoncom
        from win32com.propsys import propsys, pscon
        from win32com.shell import shell

        pythoncom.CoInitialize()
        try:
            folder = os.path.join(os.environ["APPDATA"], "Microsoft", "Windows", "Start Menu", "Programs")
            path = os.path.join(folder, f"{APP_NAME}.lnk")
            exe, script = _launch_parts()
            args = f'"{script}"' if script else ""

            def blank():
                return pythoncom.CoCreateInstance(
                    shell.CLSID_ShellLink, None, pythoncom.CLSCTX_INPROC_SERVER, shell.IID_IShellLink)

            if os.path.exists(path):
                try:
                    old = blank()
                    old.QueryInterface(pythoncom.IID_IPersistFile).Load(path)
                    props = old.QueryInterface(propsys.IID_IPropertyStore)
                    same = (
                        os.path.normcase(old.GetPath(0)[0]) == os.path.normcase(exe)
                        and old.GetArguments() == args
                        and os.path.normcase(old.GetIconLocation()[0]) == os.path.normcase(icon_path)
                        and props.GetValue(pscon.PKEY_AppUserModel_ID).GetValue() == AUMID
                    )
                    if same:
                        done.append(True)
                        return
                except Exception:
                    pass
            link = blank()
            store = link.QueryInterface(propsys.IID_IPropertyStore)
            link.SetPath(exe)
            link.SetArguments(args)
            link.SetWorkingDirectory(os.path.dirname(script or exe))
            link.SetIconLocation(icon_path, 0)
            link.SetDescription("Your phone's messages, notifications, clipboard and files on this computer")
            store.SetValue(pscon.PKEY_AppUserModel_ID, propsys.PROPVARIANTType(AUMID, pythoncom.VT_LPWSTR))
            store.Commit()
            link.QueryInterface(pythoncom.IID_IPersistFile).Save(path, True)
            done.append(True)
        finally:
            pythoncom.CoUninitialize()

    thread = threading.Thread(target=work, name="pol-shortcut")
    thread.start()
    thread.join(15)
    return bool(done)


def ensure_desktop_shortcut(icon_path: str) -> str:
    """Create/update Pol.lnk on the user's Windows Desktop with AUMID and custom icon."""
    out = []

    def work():
        import pythoncom
        from win32com.propsys import propsys, pscon
        from win32com.shell import shell, shellcon

        pythoncom.CoInitialize()
        try:
            desktop = shell.SHGetFolderPath(0, shellcon.CSIDL_DESKTOPDIRECTORY, None, 0)
            path = os.path.join(desktop, f"{APP_NAME}.lnk")
            exe, script = _launch_parts()
            args = f'"{script}"' if script else ""
            link = pythoncom.CoCreateInstance(
                shell.CLSID_ShellLink, None, pythoncom.CLSCTX_INPROC_SERVER, shell.IID_IShellLink)
            store = link.QueryInterface(propsys.IID_IPropertyStore)
            link.SetPath(exe)
            link.SetArguments(args)
            link.SetWorkingDirectory(os.path.dirname(script or exe))
            link.SetIconLocation(icon_path, 0)
            link.SetDescription("Your phone's messages, notifications, clipboard and files on this computer")
            store.SetValue(pscon.PKEY_AppUserModel_ID, propsys.PROPVARIANTType(AUMID, pythoncom.VT_LPWSTR))
            store.Commit()
            link.QueryInterface(pythoncom.IID_IPersistFile).Save(path, True)
            out.append(path)
        finally:
            pythoncom.CoUninitialize()

    thread = threading.Thread(target=work, name="pol-desktop-shortcut")
    thread.start()
    thread.join(15)
    try:
        shell32.SHChangeNotify(0x08000000, 0x0000, None, None)  # SHCNE_ASSOCCHANGED
    except Exception:
        pass
    return out[0] if out else ""


# -------------------------------------------- single instance via Named Pipe

_mutex = None
_PIPE_NAME = r"\\.\pipe\PolPhoneBridgeV2"


def first_instance() -> bool:
    global _mutex
    k32 = ctypes.WinDLL("kernel32", use_last_error=True)
    k32.CreateMutexW.restype = ctypes.c_void_p
    k32.CreateMutexW.argtypes = [ctypes.c_void_p, wintypes.BOOL, wintypes.LPCWSTR]
    _mutex = k32.CreateMutexW(None, False, "Local\\PolPhoneBridge")
    return ctypes.get_last_error() != 183


def signal_existing_instance(cmd: str = "show") -> bool:
    """Wake an already-running Pol instance via Named Pipe regardless of network port."""
    try:
        import win32file
        handle = win32file.CreateFile(
            _PIPE_NAME,
            win32file.GENERIC_WRITE,
            0, None,
            win32file.OPEN_EXISTING,
            0, None,
        )
        try:
            win32file.WriteFile(handle, json.dumps({"cmd": cmd}).encode("utf-8"))
        finally:
            win32file.CloseHandle(handle)
        return True
    except Exception:
        return False


def start_instance_pipe(on_command) -> None:
    """Listen on a local Named Pipe for wakeup signals from secondary launches."""
    def serve():
        try:
            import win32file
            import win32pipe
        except Exception:
            return
        while True:
            pipe = None
            try:
                pipe = win32pipe.CreateNamedPipe(
                    _PIPE_NAME,
                    win32pipe.PIPE_ACCESS_INBOUND,
                    win32pipe.PIPE_TYPE_MESSAGE | win32pipe.PIPE_READMODE_MESSAGE | win32pipe.PIPE_WAIT,
                    4, 1024, 1024, 0, None,
                )
                win32pipe.ConnectNamedPipe(pipe, None)
                _, data = win32file.ReadFile(pipe, 1024)
                msg = json.loads(data.decode("utf-8"))
                on_command(msg.get("cmd", "show"))
            except Exception:
                pass
            finally:
                if pipe is not None:
                    try:
                        win32pipe.DisconnectNamedPipe(pipe)
                    except Exception:
                        pass
                    try:
                        win32file.CloseHandle(pipe)
                    except Exception:
                        pass

    threading.Thread(target=serve, name="pol-pipe", daemon=True).start()


# ------------------------------------------------------------- global hotkeys

class GlobalHotkeys:
    """Win32 RegisterHotKey listener: Ctrl+Alt+P (toggle), Ctrl+Alt+V (send clipboard)."""

    MOD_ALT = 0x0001
    MOD_CONTROL = 0x0002
    MOD_NOREPEAT = 0x4000
    WM_HOTKEY = 0x0312
    WM_QUIT = 0x0012

    def __init__(self, on_toggle, on_send_clip):
        self._on_toggle = on_toggle
        self._on_send_clip = on_send_clip
        self._tid = None
        self._thread = None

    def start(self):
        if self._thread and self._thread.is_alive():
            return
        self._thread = threading.Thread(target=self._run, name="pol-hotkeys", daemon=True)
        self._thread.start()

    def stop(self):
        if self._tid:
            try:
                user32.PostThreadMessageW(self._tid, self.WM_QUIT, 0, 0)
            except Exception:
                pass
            self._tid = None

    def _run(self):
        self._tid = kernel32.GetCurrentThreadId()
        mods = self.MOD_CONTROL | self.MOD_ALT | self.MOD_NOREPEAT
        user32.RegisterHotKey(None, 1, mods, ord("P"))
        user32.RegisterHotKey(None, 2, mods, ord("V"))
        msg = wintypes.MSG()
        try:
            while user32.GetMessageW(ctypes.byref(msg), None, 0, 0) > 0:
                if msg.message == self.WM_HOTKEY:
                    if msg.wParam == 1:
                        self._on_toggle()
                    elif msg.wParam == 2:
                        self._on_send_clip()
        finally:
            user32.UnregisterHotKey(None, 1)
            user32.UnregisterHotKey(None, 2)
