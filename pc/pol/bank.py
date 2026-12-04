"""100% local, RAM-only Iranian Bank SMS parser & smart SMS inbox categorizer.

Never writes message bodies or financial data to disk.
Supports major Iranian banks (Blu, Mellat, Melli, Saman, Pasargad, Saderat,
Tejarat, Sepah, Refah, Keshavarzi, Shahr, Ayandeh, Parsian, Sina, Mehr,
Resalat, Post Bank, Day, Eghtesad Novin, Gardeshgari, Karafarin, etc.).
"""
import datetime
import re

from .otp import find_code

_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")

# Known Iranian banks: (canonical_en, canonical_fa, keywords)
_BANKS = [
    ("Blu Bank", "بلو بانک", ("blu", "blue", "بلوبانک", "بلو بانک", "بلو")),
    ("Bank Mellat", "بانک ملت", ("mellat", "ملت")),
    ("Bank Melli", "بانک ملی", ("melli", "ملی", "بام")),
    ("Bank Saman", "بانک سامان", ("saman", "سامان")),
    ("Bank Pasargad", "بانک پاسارگاد", ("pasargad", "پاسارگاد", "ویپاد", "wepod")),
    ("Bank Saderat", "بانک صادرات", ("saderat", "صادرات", "سپهر")),
    ("Bank Tejarat", "بانک تجارت", ("tejarat", "تجارت")),
    ("Bank Sepah", "بانک سپه", ("sepah", "سپه")),
    ("Bank Refah", "بانک رفاه", ("refah", "رفاه")),
    ("Bank Keshavarzi", "بانک کشاورزی", ("keshavarzi", "کشاورزی")),
    ("Bank Shahr", "بانک شهر", ("shahr", "بانک شهر", "شهرنت")),
    ("Bank Ayandeh", "بانک آینده", ("ayandeh", "آینده")),
    ("Bank Parsian", "بانک پارسیان", ("parsian", "پارسیان")),
    ("Bank Sina", "بانک سینا", ("bank sina", "بانک سینا", "سینا")),
    ("Mehr Iran", "بانک مهر ایران", ("mehr iran", "مهر ایران", "مهرایران", "قرض الحسنه مهر")),
    ("Bank Resalat", "بانک رسالت", ("resalat", "رسالت")),
    ("Eghtesad Novin", "اقتصاد نوین", ("eghtesad", "اقتصاد نوین", "اقتصادنوین")),
    ("Bank Day", "بانک دی", ("bank day", "بانک دی")),
    ("Gardeshgari", "بانک گردشگری", ("gardeshgari", "گردشگری")),
    ("Karafarin", "بانک کارآفرین", ("karafarin", "کارآفرین")),
    ("Post Bank", "پست بانک", ("postbank", "پست بانک")),
    ("Shaparak", "شاپرک", ("shaparak", "شاپرک")),
]

_BANK_HINTS = re.compile(
    r"(?:بانک|مانده|موجودی|واریز|برداشت|انتقال\s*وجه|مبلغ|ریال|تومان|حساب|شبا|کارت\s*به\s*کارت|پایا|ساتنا|بستانکار|بدهکار|bank|balance)",
    re.I,
)

_AD_SENDER = re.compile(r"^(?:\+?98|0)?(?:1000|2000|3000|5000|9000|985000|981000|982000|983000)")
_AD_BODY = re.compile(
    r"(?:لغو\s*11|لغو11|ارسال\s*11|تخفیف|جشنواره|قرعه\s*کشی|قرعه‌کشی|فروش\s*ویژه|"
    r"پیشنهاد\s*ویژه|خرید\s*اقساطی|اقساطی|ارسال\s*رایگان|بسته\s*اینترنت|بسته\s*مکالمه|"
    r"شارژ\s*هدیه|مکالمه\s*رایگان|حراج|شگفت\s*انگیز|شگفت‌انگیز|فرصت\s*محدود|فقط\s*امروز|"
    r"کد\s*تخفیف|درصد\s*تخفیف|عضویت\s*ویژه|تبلیغ|کمپین|پروموشن|جایزه|برنده\s*شو|"
    r"پیشنهاد\s*داغ|از\s*دست\s*نده|همراه\s*اول|ایرانسل|رایتل|دیجی\s*کالا|دیجی‌کالا|اسنپ\s*فود|"
    r"\boff\b|discount|promo|voucher|cashback|flash\s*sale|special\s*offer|unsubscribe|free\s*delivery|%\s*off)",
    re.I,
)
_IMPORTANT_NOTIF = re.compile(
    r"(?:واریز|برداشت|مانده|موجودی|تراکنش|کارت\s*به\s*کارت|رمز\s*پویا|کد\s*تایید|کد\s*تأیید|کد\s*ورود|"
    r"سفارش\s*شما|تحویل\s*شد|تحویل\s*داده|در\s*راه\s*است|پیک|راننده|سفر\s*شما|پرداخت\s*موفق|"
    r"verification|otp\b|arrived|delivered|driver|on\s*the\s*way|dispatched)",
    re.I,
)
_AD_NOTIF = re.compile(
    r"(?:لغو\s*11|لغو11|تخفیف|جشنواره|قرعه\s*کشی|قرعه‌کشی|فروش\s*ویژه|پیشنهاد\s*ویژه|"
    r"خرید\s*اقساطی|اقساطی|ارسال\s*رایگان|بسته\s*اینترنت|بسته\s*مکالمه|شارژ\s*هدیه|مکالمه\s*رایگان|"
    r"حراج|شگفت\s*انگیز|شگفت‌انگیز|فرصت\s*محدود|فقط\s*امروز|کد\s*تخفیف|درصد\s*تخفیف|"
    r"کمپین|پروموشن|تبلیغ|جایزه|شانس\s*برنده|برنده\s*شو|پیشنهاد\s*داغ|از\s*دست\s*نده|"
    r"امتیاز\s*هدیه|کش\s*بک|کش‌بک|تا\s*\d+\s*%|"
    r"\boff\b|discount|promo|voucher|cashback|flash\s*sale|special\s*offer|unsubscribe|free\s*delivery|%\s*off|limited\s*time)",
    re.I,
)
_MOBILE_NUM = re.compile(r"^(?:\+?98|0)?9\d{9}$")

_IN_WORDS = re.compile(r"(?:واریز|واريز|بستانکار|افزایش|برگشت|سود|حقوق|دریافت\s*وجه|نشست\s*به\s*حساب|deposited|credit|\+\s*[\d,]{4,})", re.I)
_OUT_WORDS = re.compile(r"(?:برداشت|خرید|خريد|بدهکار|کسر|پرداخت|انتقال|کارت\s*به\s*کارت|قبض|شارژ|withdraw|debit|purchase|-\s*[\d,]{4,})", re.I)

_AMOUNT_LABELED = re.compile(
    r"(?:مبلغ|برداشت|واریز|واريز|خرید|خريد|انتقال|پرداخت|کسر|بدهکار|بستانکار)\s*[:：]?\s*([+-]?[\d,٬،\.]{3,20})\s*(ریال|ريال|تومان|تومن|Rial|IRR)?",
    re.I,
)
_AMOUNT_SIGNED = re.compile(r"(?:^|\n)\s*([+-])\s*([\d,٬،]{3,20})\s*(ریال|ريال|تومان|تومن)?", re.M)
_AMOUNT_UNIT = re.compile(r"([\d,٬،]{4,20})\s*(ریال|ريال|تومان|تومن)", re.I)

_BALANCE = re.compile(
    r"(?:مانده|موجودی|موجودي|باقیمانده|balance)\s*(?:فعلی|حساب|کارت|قابل\s*برداشت)?\s*[:：]?\s*([\d,٬،\.]{3,22})\s*(ریال|ريال|تومان|تومن|Rial|IRR)?",
    re.I,
)
_CARD_LAST4 = re.compile(r"(?:کارت|حساب|card|acc)[^\d\n]{0,12}(?:\*+|x+)?(\d{4})\b", re.I)
_IBAN = re.compile(r"\bIR\d{24}\b", re.I)


def _norm(text: str) -> str:
    return (text or "").translate(_DIGITS)


def _parse_num(raw: str) -> int:
    clean = re.sub(r"[^\d]", "", raw or "")
    try:
        return int(clean) if clean else 0
    except ValueError:
        return 0


def detect_bank(address: str, body: str):
    hay = f"{address or ''} {body or ''}".lower()
    for en, fa, keys in _BANKS:
        for k in keys:
            if k in hay:
                return en, fa
    if _BANK_HINTS.search(body or ""):
        clean_addr = (address or "").strip()
        if clean_addr and not clean_addr.replace("+", "").isdigit():
            return clean_addr[:28], clean_addr[:28]
        return "Bank", "بانک"
    return None, None


def classify_thread(item: dict) -> str:
    """Categorizes a conversation thread into 'personal', 'bank', or 'ads'."""
    name = (item.get("name") or "").strip()
    addr = _norm(item.get("address") or "").strip()
    body = _norm(item.get("body") or "")

    # 1. Explicit bank or OTP messages -> 'bank'
    bank_en, _ = detect_bank(addr, body)
    has_code = bool(find_code(body))
    if bank_en and (_BANK_HINTS.search(body) or has_code):
        return "bank"
    if has_code:
        return "bank"

    # 2. Saved contact -> almost always 'personal'
    if name:
        return "personal"

    # 3. Bulk SMS shortcodes / commercial senders / ad keywords -> 'ads'
    digits_only = re.sub(r"\D", "", addr)
    if _AD_SENDER.match(addr) or _AD_BODY.search(body):
        return "ads"
    if addr and not _MOBILE_NUM.match(addr) and len(digits_only) < 7:
        return "ads"

    return "personal"


def is_ad_notification(title: str, text: str, app: str = "", pkg: str = "") -> bool:
    """Returns True for promotional / marketing push notifications that should NOT pop up desktop toasts.
    Never suppresses OTPs, banking alerts, or delivery/order/trip status notifications."""
    combined = _norm(f"{title or ''}\n{text or ''}").strip()
    if not combined:
        return False
    if find_code(combined):
        return False
    if _IMPORTANT_NOTIF.search(combined):
        return False
    return bool(_AD_NOTIF.search(combined))


def _to_toman(amount: int, unit_hint: str, full_text: str) -> int:
    if amount <= 0:
        return 0
    u = (unit_hint or "").lower()
    if "تومان" in u or "تومن" in u:
        return amount
    if "ریال" in u or "ريال" in u or "rial" in u or "irr" in u:
        return amount // 10
    # Default heuristic for Iranian banking SMS: if "تومان/تومن" appears in message without "ریال", treat as Toman; else Rial
    has_toman = ("تومان" in full_text or "تومن" in full_text) and ("ریال" not in full_text and "ريال" not in full_text)
    return amount if has_toman else amount // 10


def parse_bank_sms(msg: dict):
    """Parses a single incoming SMS into a banking transaction record, or returns None."""
    body = _norm(msg.get("body") or "")
    addr = _norm(msg.get("address") or "")
    if not body:
        return None
    bank_en, bank_fa = detect_bank(addr, body)
    if not bank_en:
        return None

    # Must have either a balance or a transaction amount + banking keyword
    bal_m = _BALANCE.search(body)
    balance_toman = _to_toman(_parse_num(bal_m.group(1)), bal_m.group(2), body) if bal_m else None

    tx_type = None
    amount_raw = 0
    amount_unit = ""

    signed_m = _AMOUNT_SIGNED.search(body)
    if signed_m:
        tx_type = "in" if signed_m.group(1) == "+" else "out"
        amount_raw = _parse_num(signed_m.group(2))
        amount_unit = signed_m.group(3) or ""
    else:
        lbl_m = _AMOUNT_LABELED.search(body)
        if lbl_m:
            raw_str = lbl_m.group(1)
            amount_raw = _parse_num(raw_str)
            amount_unit = lbl_m.group(2) or ""
            if raw_str.startswith("+"):
                tx_type = "in"
            elif raw_str.startswith("-"):
                tx_type = "out"
        else:
            # Find first amount with explicit unit that isn't the balance itself
            bal_span = bal_m.span() if bal_m else (-1, -1)
            for m in _AMOUNT_UNIT.finditer(body):
                if m.start() >= bal_span[0] and m.end() <= bal_span[1]:
                    continue
                amount_raw = _parse_num(m.group(1))
                amount_unit = m.group(2) or ""
                break

    if tx_type is None:
        if _IN_WORDS.search(body) and not _OUT_WORDS.search(body):
            tx_type = "in"
        elif _OUT_WORDS.search(body):
            tx_type = "out"
        elif _IN_WORDS.search(body):
            tx_type = "in"

    amount_toman = _to_toman(amount_raw, amount_unit, body)
    if balance_toman is None and amount_toman <= 0:
        return None
    if tx_type is None and amount_toman > 0:
        tx_type = "out"

    card_m = _CARD_LAST4.search(body)
    iban_m = _IBAN.search(body)
    return {
        "id": msg.get("id", 0),
        "bank": bank_en,
        "bank_fa": bank_fa,
        "address": addr,
        "type": tx_type or "info",
        "amount": amount_toman,
        "balance": balance_toman,
        "card": card_m.group(1) if card_m else "",
        "iban": iban_m.group(0).upper() if iban_m else "",
        "date": int(msg.get("date") or 0),
        "snippet": body.strip().replace("\n", " · ")[:160],
    }


def summarize_banking(messages: list) -> dict:
    """Builds the offline Bank Dashboard summary strictly in RAM."""
    txs = []
    for m in messages or []:
        if m.get("type", 1) != 1:
            continue
        rec = parse_bank_sms(m)
        if rec:
            txs.append(rec)
    txs.sort(key=lambda x: x["date"], reverse=True)

    # Latest balance per bank (keyed by bank + card suffix if present)
    accounts = {}
    for tx in txs:
        if tx["balance"] is None:
            continue
        key = f"{tx['bank']}|{tx['card']}"
        if key not in accounts:
            accounts[key] = {
                "bank": tx["bank"],
                "bank_fa": tx["bank_fa"],
                "card": tx["card"],
                "balance": tx["balance"],
                "date": tx["date"],
            }

    now = datetime.datetime.now()
    today_start = int(datetime.datetime(now.year, now.month, now.day).timestamp() * 1000)
    month_start = int((now - datetime.timedelta(days=30)).timestamp() * 1000)

    today_in = today_out = month_in = month_out = 0
    # 7-day daily bars (oldest -> today)
    days = []
    day_index = {}
    for offset in range(6, -1, -1):
        d = now - datetime.timedelta(days=offset)
        ds = int(datetime.datetime(d.year, d.month, d.day).timestamp() * 1000)
        entry = {"label": d.strftime("%a"), "day": d.day, "in": 0, "out": 0, "ts": ds}
        day_index[ds] = entry
        days.append(entry)

    for tx in txs:
        amt = tx["amount"]
        if amt <= 0:
            continue
        dt = tx["date"]
        if dt >= today_start:
            if tx["type"] == "in":
                today_in += amt
            elif tx["type"] == "out":
                today_out += amt
        if dt >= month_start:
            if tx["type"] == "in":
                month_in += amt
            elif tx["type"] == "out":
                month_out += amt
        if dt > 0:
            d_obj = datetime.datetime.fromtimestamp(dt / 1000.0)
            ds = int(datetime.datetime(d_obj.year, d_obj.month, d_obj.day).timestamp() * 1000)
            if ds in day_index:
                if tx["type"] == "in":
                    day_index[ds]["in"] += amt
                elif tx["type"] == "out":
                    day_index[ds]["out"] += amt

    acct_list = sorted(accounts.values(), key=lambda a: a["date"], reverse=True)
    total_balance = sum(a["balance"] for a in acct_list)
    return {
        "total_balance": total_balance,
        "accounts": acct_list,
        "today_in": today_in,
        "today_out": today_out,
        "month_in": month_in,
        "month_out": month_out,
        "daily": days,
        "transactions": txs[:80],
    }
