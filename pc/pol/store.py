"""Settings and paired phones, kept in %APPDATA%\\Pol\\config.json.

Pairing keys are encrypted with Windows DPAPI, so the file is useless to another
Windows account or machine. Message bodies are never written to disk; only
optional per-thread read timestamps (tid -> epoch ms) are kept so opened threads
stay marked read on this PC.
"""
import copy
import json
import os
import threading

from . import APP_NAME
from .wire import b64d, b64e
from .winutil import protect, unprotect

DEFAULT_SETTINGS = {
    "copy_codes": True,           # put verification codes on the clipboard as they arrive
    "clear_code_after": 120,      # seconds before auto-clearing an OTP from clipboard (0 = off)
    "otp_from_apps": True,        # also extract verification codes from app notifications
    "toast_sms": True,
    "toast_apps": True,
    "toast_calls": True,
    "mute_ad_toasts": True,       # never pop up Windows toast banners for promotional/ad SMS & push notifications
    "muted_apps": [],             # package names whose notifications stay silent on the PC
    "auto_clipboard": False,      # automatically push PC clipboard text to the phone
    "pause_media_on_call": True,  # pause Windows media playback when an incoming call rings
    "privacy_on_lock": True,      # hide toast banners when Windows is locked or presenting/fullscreen
    "low_battery_alert": True,    # show a Windows toast when phone battery drops <= 15%
    "usb_fallback": True,         # try USB ADB bridge automatically when disconnected on Wi-Fi
    "hotkeys": True,              # Ctrl+Alt+P (toggle Pol), Ctrl+Alt+V (send clipboard)
    "auto_sync_photos": False,    # silently sync new phone photos/screenshots to ~/Pictures/Pol Sync
    "photo_sync_dir": "",         # empty -> ~/Pictures/Pol Sync
    "scratchpad": "",             # live two-way shared note between PC and phone
    "theme": "auto",              # "auto", "light", or "dark"
    "lang": "en",                 # "en" or "fa"
    "jalali": False,              # Persian solar calendar dates
    "downloads_dir": "",          # empty -> ~/Downloads/Pol
}


def default_downloads_dir() -> str:
    return os.path.join(os.path.expanduser("~"), "Downloads", APP_NAME)


def default_photo_sync_dir() -> str:
    return os.path.join(os.path.expanduser("~"), "Pictures", f"{APP_NAME} Sync")


class Store:
    def __init__(self, folder=None):
        self.folder = folder or os.path.join(os.environ.get("APPDATA", "."), APP_NAME)
        os.makedirs(self.folder, exist_ok=True)
        self._path = os.path.join(self.folder, "config.json")
        self._lock = threading.RLock()
        self.settings = copy.deepcopy(DEFAULT_SETTINGS)
        self.devices = []       # list of {"id", "psk": bytes, "name", "last_ip", "manual_host", "read_up_to"}
        self.active_id = None
        self._load()

    @property
    def device(self):
        with self._lock:
            if not self.devices:
                return None
            for d in self.devices:
                if d["id"] == self.active_id:
                    return d
            self.active_id = self.devices[0]["id"]
            return self.devices[0]

    @device.setter
    def device(self, value):
        with self._lock:
            if value is None:
                if self.active_id:
                    self.devices = [d for d in self.devices if d["id"] != self.active_id]
                else:
                    self.devices = []
                self.active_id = self.devices[0]["id"] if self.devices else None
                return
            entry = {
                "id": value["id"],
                "psk": value["psk"],
                "name": value.get("name", ""),
                "last_ip": value.get("last_ip", ""),
                "manual_host": value.get("manual_host", ""),
                "read_up_to": dict(value.get("read_up_to") or {}),
            }
            for i, d in enumerate(self.devices):
                if d["id"] == entry["id"]:
                    self.devices[i] = entry
                    self.active_id = entry["id"]
                    return
            self.devices.append(entry)
            self.active_id = entry["id"]

    def get_device(self, pair_id: str):
        with self._lock:
            for d in self.devices:
                if d["id"] == pair_id:
                    return d
            return None

    def select_device(self, pair_id: str) -> bool:
        with self._lock:
            if any(d["id"] == pair_id for d in self.devices):
                self.active_id = pair_id
                self.save()
                return True
            return False

    def remove_device(self, pair_id: str):
        with self._lock:
            self.devices = [d for d in self.devices if d["id"] != pair_id]
            if self.active_id == pair_id:
                self.active_id = self.devices[0]["id"] if self.devices else None
            self.save()

    def public_devices(self):
        with self._lock:
            return [
                {
                    "id": d["id"],
                    "name": d.get("name", ""),
                    "last_ip": d.get("last_ip", ""),
                    "manual_host": d.get("manual_host", ""),
                    "active": d["id"] == self.active_id,
                }
                for d in self.devices
            ]

    def settings_copy(self) -> dict:
        with self._lock:
            return copy.deepcopy(self.settings)

    def update_setting(self, key: str, value):
        with self._lock:
            if key in DEFAULT_SETTINGS:
                self.settings[key] = value
                self.save()

    def mark_read(self, pair_id: str, tid, ts: int):
        with self._lock:
            dev = self.get_device(pair_id)
            if not dev:
                return
            ru = dev.setdefault("read_up_to", {})
            key = str(tid)
            if int(ts) > int(ru.get(key, 0)):
                ru[key] = int(ts)
                if len(ru) > 500:
                    # Keep the newest 400 threads
                    trimmed = sorted(ru.items(), key=lambda kv: kv[1], reverse=True)[:400]
                    dev["read_up_to"] = dict(trimmed)
                self.save()

    def read_up_to(self, pair_id: str) -> dict:
        with self._lock:
            dev = self.get_device(pair_id)
            return dict(dev.get("read_up_to") or {}) if dev else {}

    def downloads_folder(self) -> str:
        with self._lock:
            custom = (self.settings.get("downloads_dir") or "").strip()
        path = custom or default_downloads_dir()
        os.makedirs(path, exist_ok=True)
        return path

    def photo_sync_folder(self) -> str:
        with self._lock:
            custom = (self.settings.get("photo_sync_dir") or "").strip()
        path = custom or default_photo_sync_dir()
        os.makedirs(path, exist_ok=True)
        return path

    def _decode_device(self, dev: dict):
        return {
            "id": dev["id"],
            "psk": unprotect(b64d(dev["psk"])),
            "name": dev.get("name", ""),
            "last_ip": dev.get("last_ip", ""),
            "manual_host": dev.get("manual_host", ""),
            "read_up_to": {str(k): int(v) for k, v in (dev.get("read_up_to") or {}).items()},
        }

    def _load(self):
        try:
            with open(self._path, encoding="utf-8") as fh:
                raw = json.load(fh)
        except (OSError, ValueError):
            return
        for key, value in (raw.get("settings") or {}).items():
            if key not in DEFAULT_SETTINGS:
                continue
            default = DEFAULT_SETTINGS[key]
            if isinstance(default, bool) and isinstance(value, bool):
                self.settings[key] = value
            elif isinstance(default, int) and not isinstance(default, bool) and isinstance(value, int):
                self.settings[key] = value
            elif isinstance(default, str) and isinstance(value, str):
                self.settings[key] = value
            elif isinstance(default, list) and isinstance(value, list):
                self.settings[key] = [str(x) for x in value if x]

        loaded = []
        raw_devices = raw.get("devices")
        if isinstance(raw_devices, list):
            for d in raw_devices:
                if isinstance(d, dict):
                    try:
                        loaded.append(self._decode_device(d))
                    except (OSError, KeyError, ValueError):
                        pass
        elif isinstance(raw.get("device"), dict):
            # Migrate v1 single-device format seamlessly
            try:
                loaded.append(self._decode_device(raw["device"]))
            except (OSError, KeyError, ValueError):
                pass
        self.devices = loaded
        act = raw.get("active_id")
        if act and any(d["id"] == act for d in loaded):
            self.active_id = act
        elif loaded:
            self.active_id = loaded[0]["id"]

    def save(self):
        with self._lock:
            encoded = []
            for d in self.devices:
                encoded.append({
                    "id": d["id"],
                    "psk": b64e(protect(d["psk"])),
                    "name": d.get("name", ""),
                    "last_ip": d.get("last_ip", ""),
                    "manual_host": d.get("manual_host", ""),
                    "read_up_to": d.get("read_up_to") or {},
                })
            raw = {
                "version": 2,
                "settings": self.settings,
                "active_id": self.active_id,
                "devices": encoded,
                "device": encoded[0] if encoded else None,
            }
            tmp = self._path + ".tmp"
            with open(tmp, "w", encoding="utf-8") as fh:
                json.dump(raw, fh, ensure_ascii=False, indent=1)
            os.replace(tmp, self._path)
