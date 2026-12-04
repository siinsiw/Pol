"""OTP Engine 2.0: extracts verification codes from Persian & English SMS and app notifications.

Keeps a short-lived in-memory history (never written to disk) so codes can be
re-copied from the tray or header even if the clipboard gets overwritten.
"""
import re
import threading
import time

_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")

# Keywords that strongly indicate an OTP / verification code
_WORD = (
    r"(?:رمز\s*پویا|رمز\s*دوم|رمز\s*یکبار\s*مصرف|رمز\s*یک‌بار\s*مصرف|"
    r"رمز\s*ورود|رمز\s*تایید|رمز\s*تأیید|رمز|"
    r"کد\s*تایید|کد\s*تأیید|کد\s*تائید|کد\s*ورود|کد\s*فعالسازی|کد\s*فعال‌سازی|کد\s*امنیتی|"
    r"كد\s*تایید|كد\s*تأیید|كد\s*ورود|کد|كد|"
    r"تایید|تأیید|تائید|فعال‌سازی|فعالسازی|"
    r"verification\s*code|security\s*code|login\s*code|sign[\s-]?in\s*code|"
    r"one[\s-]?time\s*(?:password|passcode|code)|auth\s*code|"
    r"code|otp|passcode|password|pin|verification|2fa)"
)

# Negative keywords immediately adjacent to "کد"/"code" that mean it's NOT an OTP
_NOT_OTP_PHRASE = re.compile(
    r"(?:کد|كد)\s*(?:ملی|پستی|پیگیری|رهگیری|سفارش|شعبه|اقتصادی|اشتراک|مشتری|تخفیف|کاربری|تراکنش)"
    r"|(?:tracking|postal|zip|order|promo|coupon|discount|reference|ref|account|invoice|branch)\s*(?:code|id|number|#)",
    re.I,
)

# Standalone 4-8 digits, optionally split once like 123-456 or 123 456 (3+3)
_NUM = r"(?<![\d,./:])(?<!\d-)(\d{4,8}|\d{3}[-\s]\d{3})(?![\d,/:]|\.\d|-\d)"
# Google-style G-123456 or prefixed codes
_GOOGLE = re.compile(r"\bG-(\d{6})\b")

_AFTER = re.compile(_WORD + r"[^\d\n]{0,28}?" + _NUM, re.I)
_BEFORE = re.compile(_NUM + r"[^\d\n]{0,28}?" + _WORD, re.I)

# Shortline heuristic: e.g. "123456\n@domain.com #123456" (WebOTP format)
_WEB_OTP = re.compile(r"@[\w.-]+\s+#(\d{4,8})\b")


def _clean_code(raw: str) -> str:
    return re.sub(r"[-\s]", "", raw)


def find_code(text: str):
    if not text:
        return None
    plain = text.translate(_DIGITS)

    # WebOTP standard format (@example.com #123456)
    m = _WEB_OTP.search(plain)
    if m:
        return m.group(1)

    # Google G-XXXXXX format
    m = _GOOGLE.search(plain)
    if m:
        return m.group(1)

    # Mask out non-OTP phrases like "کد ملی 0012345678", "کد پیگیری 849201", "order code 4921"
    # so they don't trigger _WORD while still letting a real OTP elsewhere in the same message match!
    scrubbed = _NOT_OTP_PHRASE.sub(" ", plain)

    # Also ignore lines containing Sheba/IBAN or 16-digit card numbers if no OTP keyword is on them
    for pattern in (_AFTER, _BEFORE):
        for match in pattern.finditer(scrubbed):
            raw = match.group(1)
            code = _clean_code(raw)
            # Reject obvious 4-digit years like 1404/1405 or 2025/2026 if matched ambiguously
            if len(code) == 4 and code in ("1399", "1400", "1401", "1402", "1403", "1404", "1405", "1406", "2024", "2025", "2026", "2027"):
                # Only allow if preceded by an explicit OTP word on the same span
                span_text = match.group(0).lower()
                if not any(w in span_text for w in ("رمز", "otp", "passcode", "pin", "تایید", "تأیید", "verification")):
                    continue
            return code
    return None


class OtpHistory:
    """In-memory ring of recently seen OTP codes (TTL 10 minutes, never persisted)."""

    def __init__(self, ttl: int = 600, max_items: int = 10):
        self._ttl = ttl
        self._max = max_items
        self._lock = threading.Lock()
        self._items = []  # list of {"code", "source", "time"}

    def add(self, code: str, source: str) -> None:
        if not code:
            return
        now = time.time()
        with self._lock:
            self._prune(now)
            self._items = [x for x in self._items if x["code"] != code]
            self._items.insert(0, {"code": code, "source": source or "", "time": int(now * 1000)})
            del self._items[self._max:]

    def list(self) -> list:
        with self._lock:
            self._prune(time.time())
            return list(self._items)

    def latest(self):
        items = self.list()
        return items[0] if items else None

    def clear(self) -> None:
        with self._lock:
            self._items.clear()

    def _prune(self, now: float) -> None:
        cutoff = (now - self._ttl) * 1000
        self._items = [x for x in self._items if x["time"] >= cutoff]
