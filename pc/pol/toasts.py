"""Windows notifications: SMS (inline reply + OTP), app notifications (images, actions, reply, OTP),
incoming calls (decline + quick SMS reply), clipboard/URLs, received files, and low battery.
"""
import logging
import os
from collections import OrderedDict

from windows_toasts import (
    InteractableWindowsToaster,
    Toast,
    ToastButton,
    ToastDisplayImage,
    ToastImagePosition,
    ToastInputTextBox,
    ToastScenario,
)

from . import APP_TITLE, AUMID

log = logging.getLogger("pol.toasts")


def _clip(text, limit):
    text = (text or "").strip()
    return text if len(text) <= limit else text[: limit - 1] + "…"


class Toasts:
    def __init__(self, on_action):
        """on_action(kind, data) is called from a Windows thread when a toast is used."""
        self._act = on_action
        self._toaster = InteractableWindowsToaster(APP_TITLE, AUMID)
        self._by_key = OrderedDict()
        self._call = None

    def _show(self, toast):
        try:
            self._toaster.show_toast(toast)
        except Exception:
            log.exception("toast failed")

    def _image(self, toast, path, position=ToastImagePosition.AppLogo):
        if path and os.path.exists(path):
            try:
                toast.AddImage(ToastDisplayImage.fromPath(path, position=position))
            except Exception:
                pass

    def test(self):
        toast = Toast(["Pol notifications work", "Messages and alerts from your phone will show up like this."])
        toast.on_activated = lambda args: self._act("open", {})
        try:
            self._toaster.show_toast(toast)
        except Exception as exc:
            log.exception("test toast failed")
            return {"ok": False, "err": str(exc)}
        return {"ok": True, "blocked": self.blocked()}

    def blocked(self):
        try:
            setting = int(self._toaster.toastNotifier.setting)
        except Exception:
            return None
        return {1: "app", 2: "user", 3: "policy", 4: "app"}.get(setting)

    def sms(self, who, address, body, code, copied):
        toast = Toast([_clip(who, 60), _clip(body, 280)])
        if code:
            if copied:
                toast.attribution_text = f"Code {code} copied"
            else:
                toast.AddAction(ToastButton(f"Copy {code}", "copy"))
        box = ToastInputTextBox("reply", placeholder="Reply…")
        toast.AddInput(box)
        toast.AddAction(ToastButton("Send", "reply", relatedInput=box))

        def activated(args):
            if args.arguments == "reply":
                text = (args.inputs or {}).get("reply", "").strip()
                if text:
                    self._act("sms_reply", {"address": address, "text": text})
            elif args.arguments == "copy":
                self._act("copy", {"text": code})
            else:
                self._act("open_sms", {"address": address})

        toast.on_activated = activated
        self._show(toast)

    def app(self, key, app, title, text, icon_path, can_reply,
            hero_path=None, actions=None, code=None, copied=False):
        old = self._by_key.pop(key, None)
        if old is not None:
            self._withdraw(old)
        toast = Toast([_clip(title or app, 70), _clip(text, 280)])
        toast.attribution_text = f"{app} · Code {code} copied" if (code and copied) else app
        self._image(toast, icon_path, ToastImagePosition.AppLogo)
        if hero_path:
            self._image(toast, hero_path, ToastImagePosition.Hero)

        if can_reply:
            box = ToastInputTextBox("reply", placeholder="Reply…")
            toast.AddInput(box)
            toast.AddAction(ToastButton("Send", "reply", relatedInput=box))

        if code and not copied:
            toast.AddAction(ToastButton(f"Copy {code}", "copy"))

        # Up to 2 non-reply notification action buttons (e.g. Mark as read, Archive)
        extra_actions = (actions or [])[:2 if not can_reply else 1]
        for act in extra_actions:
            idx = act.get("i")
            lbl = _clip(act.get("label", ""), 24)
            if lbl and idx is not None:
                toast.AddAction(ToastButton(lbl, f"act:{idx}"))

        def activated(args):
            arg = args.arguments or ""
            if arg == "reply":
                rtext = (args.inputs or {}).get("reply", "").strip()
                if rtext:
                    self._act("notif_reply", {"key": key, "text": rtext})
            elif arg == "copy" and code:
                self._act("copy", {"text": code})
            elif arg.startswith("act:"):
                try:
                    self._act("notif_action", {"key": key, "index": int(arg.split(":", 1)[1])})
                except ValueError:
                    pass
            else:
                self._act("open_notifs", {})

        toast.on_activated = activated
        self._by_key[key] = toast
        while len(self._by_key) > 80:
            self._by_key.popitem(last=False)
        self._show(toast)

    def gone(self, key):
        toast = self._by_key.pop(key, None)
        if toast is not None:
            self._withdraw(toast)

    def call(self, who, number=""):
        self.call_ended()
        toast = Toast(["Incoming call", _clip(who, 80)], scenario=ToastScenario.IncomingCall)
        if number:
            box = ToastInputTextBox("sms", placeholder="Decline & send SMS…")
            toast.AddInput(box)
            toast.AddAction(ToastButton("Decline & SMS", "reject_sms", relatedInput=box))
        toast.AddAction(ToastButton("Decline", "reject"))
        toast.AddAction(ToastButton("Close", "close"))

        def activated(args):
            if args.arguments == "reject":
                self._act("call_reject", {})
            elif args.arguments == "reject_sms" and number:
                msg = (args.inputs or {}).get("sms", "").strip() or "Can't talk right now, I'll call you back."
                self._act("call_reject_sms", {"address": number, "text": msg})

        toast.on_activated = activated
        self._call = toast
        self._show(toast)

    def call_ended(self):
        if self._call is not None:
            self._withdraw(self._call)
            self._call = None

    def clipboard(self, preview, url=None):
        toast = Toast(["Clipboard from phone", _clip(preview, 180)])
        if url:
            toast.AddAction(ToastButton("Open link", "open_url"))

        def activated(args):
            if args.arguments == "open_url" and url:
                self._act("open_url", {"url": url})
            else:
                self._act("open", {})

        toast.on_activated = activated
        self._show(toast)

    def file_received(self, name, path):
        toast = Toast(["File received from phone", _clip(name, 120)])
        toast.AddAction(ToastButton("Open", "open_file"))
        toast.AddAction(ToastButton("Show in folder", "reveal"))

        def activated(args):
            if args.arguments == "open_file":
                self._act("open_path", {"path": path})
            elif args.arguments == "reveal":
                self._act("reveal_path", {"path": path})
            else:
                self._act("open_files", {})

        toast.on_activated = activated
        self._show(toast)

    def camera_captured(self, name, path, copied=True):
        sub = "Copied to PC clipboard & saved" if copied else _clip(name, 120)
        toast = Toast(["Captured from phone camera", sub])
        self._image(toast, path, ToastImagePosition.Hero)
        toast.AddAction(ToastButton("Open", "open_file"))
        toast.AddAction(ToastButton("Show in folder", "reveal"))

        def activated(args):
            if args.arguments == "open_file":
                self._act("open_path", {"path": path})
            elif args.arguments == "reveal":
                self._act("reveal_path", {"path": path})
            else:
                self._act("open_files", {})

        toast.on_activated = activated
        self._show(toast)

    def low_battery(self, name, percent):
        toast = Toast([f"{_clip(name, 40)} battery low", f"Battery is at {percent}% — plug in your phone."])
        toast.on_activated = lambda args: self._act("open", {})
        self._show(toast)

    def _withdraw(self, toast):
        try:
            self._toaster.remove_toast(toast)
        except Exception:
            pass
