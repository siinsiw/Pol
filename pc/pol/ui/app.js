'use strict';

const $ = (sel, root = document) => root.querySelector(sel);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => (
  { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
let api = null;

/* ------------------------------------------------------------------ i18n */

const I18N = {
  en: {
    incoming_call: 'Incoming call',
    decline: 'Decline',
    decline_sms: 'Decline & SMS',
    snoozed_banner: 'Notifications are snoozed on this computer.',
    resume: 'Resume',
    drop_title: 'Drop files to send to your phone',
    pair_title: 'Connect your phone to this computer',
    pair_desc: 'Open Pol on your phone, tap <b>Scan code</b> and point the camera at this square.',
    pair_quiet: 'Both devices need to be on the same Wi-Fi. No account, no cloud, end-to-end encrypted with forward secrecy.',
    this_pc: 'This computer',
    net_addr: 'Network address',
    pair_wait: 'Waiting for your phone…',
    pair_err: "This computer isn't on any network. Turn on Wi-Fi.",
    try_again: 'Try again',
    back: 'Back',
    send_clip_tip: 'Send PC clipboard to phone (Ctrl+Alt+V)',
    last_code: 'Last code',
    nav_sms: 'Messages',
    nav_bank: 'Bank',
    nav_notifs: 'Notifications',
    nav_calls: 'Calls',
    nav_photos: 'Photos',
    nav_mirror: 'Mirror & Ctrl',
    nav_files: 'Files & Clip',
    nav_settings: 'Settings',
    cat_all: 'All',
    cat_personal: 'Personal',
    cat_bank: 'Bank & OTP',
    cat_ads: 'Ads',
    bank_title: 'Bank Dashboard',
    bank_sub: "100% local & RAM-only · parsed directly from your phone's banking SMS",
    toman: 'T',
    total_balance: 'Total balance',
    today_flow: 'Today',
    month_flow: 'Last 30 days',
    bank_accounts: 'Accounts',
    bank_7d: 'Last 7 days (In / Out)',
    bank_txs: 'Recent transactions',
    bank_empty: 'No banking SMS found yet.',
    bank_loading: 'Reading banking SMS locally…',
    bank_in: 'In',
    bank_out: 'Out',
    copy_iban: 'Copy IBAN',
    cam_capture: 'Capture from camera',
    cam_opened: 'Camera opened on phone…',
    cam_canceled: 'Camera capture canceled',
    cam_ready: 'Captured from phone camera',
    cam_copied: 'Copied to clipboard & saved',
    cam_saved: 'Saved to Downloads/Pol',
    sync_folder: 'Sync folder',
    auto_sync_off: 'Auto-sync: Off',
    auto_sync_on: 'Auto-sync: On',
    photo_synced_msg: 'Auto-synced photo: {name}',
    mirror_title: 'Screen Mirror & Phone Controls',
    launch_scrcpy: 'Launch scrcpy',
    mirror_start: 'Start Wi-Fi mirror',
    mirror_stop: 'Stop mirror',
    mirror_ready: 'Live encrypted Wi-Fi mirror',
    mirror_hint: 'Click Start Wi-Fi mirror and tap "Start now" on your phone. Zero cable, zero cloud.',
    mirror_prompt: 'Confirm "Start now" on your phone…',
    ctrl_perm_hint: 'To click, swipe and type on the mirror, turn on <b>Pol Remote Control</b> in your phone\'s Accessibility settings.',
    open_a11y_btn: 'Open Accessibility on phone',
    a11y_opened: 'Accessibility settings opened on phone — enable Pol Remote Control',
    ctrl_perm_toast: 'Enable "Pol Remote Control" in phone Accessibility settings first',
    mirror_ctrl_tip: 'Click = Tap · Hold = Long press · Drag = Swipe · Wheel = Scroll · Right-click = Back',
    mirror_kbd_ph: 'Type on phone (Persian / English) & Enter…',
    ringer_mode: 'Ringer mode',
    ring_normal: 'Ring',
    ring_vibrate: 'Vibrate',
    ring_silent: 'Silent',
    ringer_dnd: 'Switched to Vibrate (Silent needs DND access on Android)',
    vol_media: 'Media volume',
    vol_ring: 'Ring volume',
    scratchpad_title: 'Shared Scratchpad',
    scratchpad_ph: 'Quick note synced live between your PC and phone…',
    copy_btn: 'Copy',
    copied_text: 'Copied to clipboard',
    send_pc_img: 'Send PC screenshot',
    img_sent: 'Screenshot sent to phone',
    img_empty: 'No image in PC clipboard (try Win+Shift+S)',
    dismiss_btn: 'Dismiss',
    new_sms: 'New',
    search_ph: 'Search messages (Ctrl+K)',
    sms_perm: "Pol on your phone isn't allowed to read/send SMS. Open Pol on the phone and allow it.",
    notifs_title: 'Phone notifications',
    snooze_1h: 'Snooze 1h',
    snooze_off: 'Resume',
    dismiss_all: 'Dismiss all',
    notif_perm: 'Notification access is off on the phone. Turn on <b>App notifications</b> in Pol on your phone.',
    calls_title: 'Recent calls',
    dial_ph: 'Number to dial…',
    call_btn: 'Call on phone',
    refresh: 'Refresh',
    calls_perm: 'Call log access is off on the phone. Allow <b>Calls</b> in Pol on your phone.',
    photos_title: 'Recent phone photos',
    photos_perm: 'Photo access is off on the phone. Allow <b>Recent photos</b> in Pol on your phone.',
    files_title: 'Files & Clipboard',
    open_folder: 'Open Downloads',
    send_files: 'Send files to phone',
    clip_bridge: 'Clipboard, Screenshots & Links',
    clip_hint: 'Send text, copied screenshots (Win+Shift+S), or open a URL directly on your phone (Ctrl+Alt+V).',
    clip_ph: 'Paste text or https:// link to send to phone…',
    send: 'Send',
    open_on_phone: 'Open URL',
    send_pc_clip: 'Send PC clipboard',
    transfers_head: 'Transfers (or drag & drop files anywhere in this window)',
    settings_title: 'Settings',
    today: 'Today',
    yesterday: 'Yesterday',
    connected: 'Connected',
    charging: 'Charging',
    searching: 'Looking for your phone…',
    you_prefix: 'You: ',
    nothing_found: 'Nothing found.',
    no_messages: 'No messages yet.',
    offline_msgs: 'Phone not connected. Messages appear here once it connects.',
    older_convs: 'Older conversations',
    older_msgs: 'Older messages',
    pick_conv: 'Pick a conversation, or start one with New (Ctrl+N).',
    recipient_ph: 'Contact name or phone number…',
    msg_ph: 'Message…  (Enter to send, Shift+Enter for a new line)',
    offline_ph: 'Phone not connected',
    sending: 'Sending…',
    not_sent: 'Not sent',
    retry: 'Retry',
    copy_code: 'Copy code',
    code_copied: 'Code {code} copied',
    no_notifs: 'No notifications on the phone.',
    no_calls: 'No recent calls.',
    no_photos: 'No photos found on the phone.',
    no_transfers: 'No transfers yet. Drop files here or share from your phone.',
    load_more: 'Load more',
    copy_img: 'Copy',
    save_img: 'Save',
    copied_img: 'Image copied to clipboard',
    saved_img: 'Photo saved to Downloads/Pol',
    clip_sent: 'Sent to phone clipboard',
    clip_empty: 'PC clipboard is empty',
    url_opened: 'Opened link on phone',
    dial_sent: 'Opened dialer on phone',
    ringing_on: 'Stop ringing',
    ringing_off: 'Find my phone',
    quick_sms_default: "Can't talk right now, I'll call you back.",
    call_missed: 'Missed',
    call_in: 'Incoming',
    call_out: 'Outgoing',
    call_rejected: 'Declined',
    msg_btn: 'Message',
    call_short: 'Call',
    open: 'Open',
    show_folder: 'Folder',
    reply: 'Reply',
    mute_app: 'Mute app',
    unmute: 'Unmute',
    dismiss: 'Dismiss',
    muted: 'muted',
    reply_ph: 'Reply…',
    reply_sent: 'Reply sent',
    reply_failed: 'Reply was not sent',
    allowed: 'Allowed',
    not_allowed: 'Not allowed on phone',
  },
  fa: {
    incoming_call: 'تماس ورودی',
    decline: 'رد تماس',
    decline_sms: 'رد و پیامک',
    snoozed_banner: 'اعلان‌ها روی این کامپیوتر موقتاً بی‌صدا هستند.',
    resume: 'ادامه',
    drop_title: 'فایل‌ها را اینجا رها کنید تا به گوشی ارسال شوند',
    pair_title: 'گوشی خود را به این کامپیوتر وصل کنید',
    pair_desc: 'پُل را روی گوشی باز کنید، <b>اسکن کد QR</b> را بزنید و دوربین را به این مربع بگیرید.',
    pair_quiet: 'هر دو دستگاه روی یک وای‌فای باشند. بدون اکانت و کلود، با رمزنگاری سرتاسری.',
    this_pc: 'این کامپیوتر',
    net_addr: 'آدرس شبکه',
    pair_wait: 'در انتظار گوشی شما…',
    pair_err: 'این کامپیوتر به شبکه‌ای متصل نیست. وای‌فای را روشن کنید.',
    try_again: 'تلاش مجدد',
    back: 'بازگشت',
    send_clip_tip: 'ارسال کلیپ‌بورد کامپیوتر به گوشی (Ctrl+Alt+V)',
    last_code: 'آخرین کد',
    nav_sms: 'پیامک‌ها',
    nav_bank: 'بانک و مالی',
    nav_notifs: 'اعلان‌ها',
    nav_calls: 'تماس‌ها',
    nav_photos: 'عکس‌ها',
    nav_mirror: 'آینه و کنترل',
    nav_files: 'فایل و کلیپ‌بورد',
    nav_settings: 'تنظیمات',
    cat_all: 'همه',
    cat_personal: 'شخصی',
    cat_bank: 'بانک و کد',
    cat_ads: 'تبلیغاتی',
    bank_title: 'داشبورد بانکی',
    bank_sub: '۱۰۰٪ آفلاین و فقط در RAM · تحلیل مستقیم از پیامک‌های بانکی گوشی',
    toman: 'تومان',
    total_balance: 'مجموع موجودی',
    today_flow: 'امروز',
    month_flow: '۳۰ روز اخیر',
    bank_accounts: 'حساب‌ها',
    bank_7d: '۷ روز اخیر (واریز / برداشت)',
    bank_txs: 'تراکنش‌های اخیر',
    bank_empty: 'هنوز پیامک بانکی پیدا نشد.',
    bank_loading: 'در حال تحلیل آفلاین پیامک‌های بانکی…',
    bank_in: 'واریز',
    bank_out: 'برداشت',
    copy_iban: 'کپی شبا',
    cam_capture: 'عکاسی با دوربین گوشی',
    cam_opened: 'دوربین روی گوشی باز شد…',
    cam_canceled: 'عکاسی لغو شد',
    cam_ready: 'عکس از دوربین گوشی دریافت شد',
    cam_copied: 'در کلیپ‌بورد کپی و ذخیره شد',
    cam_saved: 'در Downloads/Pol ذخیره شد',
    sync_folder: 'پوشه همگام‌سازی',
    auto_sync_off: 'سینک خودکار: خاموش',
    auto_sync_on: 'سینک خودکار: روشن',
    photo_synced_msg: 'عکس همگام‌سازی شد: {name}',
    mirror_title: 'نمایش صفحه و کنترل گوشی',
    launch_scrcpy: 'اجرای scrcpy',
    mirror_start: 'شروع نمایش صفحه',
    mirror_stop: 'توقف نمایش',
    mirror_ready: 'نمایش زنده و رمزنگاری‌شده روی وای‌فای',
    mirror_hint: 'دکمه شروع را بزنید و روی گوشی «Start now» را تأیید کنید. بدون کابل، بدون کلود.',
    mirror_prompt: 'روی گوشی گزینه Start now را تأیید کنید…',
    ctrl_perm_hint: 'برای کلیک، اسکرول و تایپ روی گوشی، گزینه <b>کنترل از راه دور پُل</b> را در تنظیمات دسترسی‌پذیری (Accessibility) گوشی روشن کنید.',
    open_a11y_btn: 'باز کردن تنظیمات روی گوشی',
    a11y_opened: 'تنظیمات دسترسی‌پذیری روی گوشی باز شد — «پُل» را فعال کنید',
    ctrl_perm_toast: 'ابتدا «کنترل از راه دور پُل» را در Accessibility گوشی روشن کنید',
    mirror_ctrl_tip: 'کلیک = لمس · نگه داشتن = لمس طولانی · کشیدن = اسوایپ · اسکرول موس · راست‌کلیک = بازگشت',
    mirror_kbd_ph: 'تایپ روی گوشی (فارسی / انگلیسی) و Enter…',
    ringer_mode: 'حالت صدای گوشی',
    ring_normal: 'زنگ',
    ring_vibrate: 'ویبره',
    ring_silent: 'سکوت',
    ringer_dnd: 'روی ویبره قرار گرفت (سکوت کامل نیاز به دسترسی DND اندروید دارد)',
    vol_media: 'صدای مدیا',
    vol_ring: 'صدای زنگ',
    scratchpad_title: 'یادداشت مشترک دوطرفه',
    scratchpad_ph: 'یادداشت سریع با همگام‌سازی زنده بین کامپیوتر و گوشی…',
    copy_btn: 'کپی',
    copied_text: 'در کلیپ‌بورد کپی شد',
    send_pc_img: 'ارسال اسکرین‌شات PC',
    img_sent: 'اسکرین‌شات به گوشی ارسال شد',
    img_empty: 'عکسی در کلیپ‌بورد نیست (با Win+Shift+S بگیرید)',
    dismiss_btn: 'بستن',
    new_sms: 'جدید',
    search_ph: 'جست‌وجو در پیام‌ها (Ctrl+K)',
    sms_perm: 'دسترسی پیامک روی گوشی فعال نیست. پُل را روی گوشی باز کنید و اجازه دهید.',
    notifs_title: 'اعلان‌های گوشی',
    snooze_1h: 'سکوت ۱ ساعته',
    snooze_off: 'لغو سکوت',
    dismiss_all: 'پاک کردن همه',
    notif_perm: 'دسترسی اعلان‌ها روی گوشی خاموش است. در پُل گوشی آن را فعال کنید.',
    calls_title: 'تماس‌های اخیر',
    dial_ph: 'شماره برای تماس…',
    call_btn: 'تماس روی گوشی',
    refresh: 'به‌روزرسانی',
    calls_perm: 'دسترسی تاریخچه تماس روی گوشی خاموش است.',
    photos_title: 'عکس‌های اخیر گوشی',
    photos_perm: 'دسترسی عکس‌ها روی گوشی خاموش است. «عکس‌های اخیر» را در گوشی فعال کنید.',
    files_title: 'فایل‌ها و کلیپ‌بورد',
    open_folder: 'پوشه دانلودها',
    send_files: 'ارسال فایل به گوشی',
    clip_bridge: 'کلیپ‌بورد، اسکرین‌شات و لینک',
    clip_hint: 'متن یا اسکرین‌شات کپی‌شده (Win+Shift+S) بفرستید یا لینک را مستقیم روی گوشی باز کنید (Ctrl+Alt+V).',
    clip_ph: 'متن یا لینک https:// برای ارسال به گوشی…',
    send: 'ارسال',
    open_on_phone: 'باز کردن لینک',
    send_pc_clip: 'ارسال کلیپ‌بورد PC',
    transfers_head: 'انتقال فایل‌ها (یا فایل را هرجای پنجره بکشید و رها کنید)',
    settings_title: 'تنظیمات',
    today: 'امروز',
    yesterday: 'دیروز',
    connected: 'متصل',
    charging: 'در حال شارژ',
    searching: 'در جست‌وجوی گوشی…',
    you_prefix: 'شما: ',
    nothing_found: 'موردی پیدا نشد.',
    no_messages: 'هنوز پیامی نیست.',
    offline_msgs: 'گوشی متصل نیست. پس از اتصال، پیام‌ها اینجا نمایش داده می‌شوند.',
    older_convs: 'مکالمات قدیمی‌تر',
    older_msgs: 'پیام‌های قدیمی‌تر',
    pick_conv: 'یک مکالمه انتخاب کنید یا پیام جدید بزنید (Ctrl+N).',
    recipient_ph: 'نام مخاطب یا شماره تلفن…',
    msg_ph: 'پیام…  (Enter برای ارسال، Shift+Enter خط جدید)',
    offline_ph: 'گوشی متصل نیست',
    sending: 'در حال ارسال…',
    not_sent: 'ارسال نشد',
    retry: 'تلاش مجدد',
    copy_code: 'کپی کد',
    code_copied: 'کد {code} کپی شد',
    no_notifs: 'اعلانی روی گوشی نیست.',
    no_calls: 'تماس اخیری ثبت نشده.',
    no_photos: 'عکسی در گوشی پیدا نشد.',
    no_transfers: 'هنوز انتقالی انجام نشده. فایل بکشید یا از گوشی Share کنید.',
    load_more: 'بارگذاری بیشتر',
    copy_img: 'کپی عکس',
    save_img: 'ذخیره',
    copied_img: 'عکس در کلیپ‌بورد کپی شد',
    saved_img: 'عکس در Downloads/Pol ذخیره شد',
    clip_sent: 'به کلیپ‌بورد گوشی ارسال شد',
    clip_empty: 'کلیپ‌بورد کامپیوتر خالی است',
    url_opened: 'لینک روی گوشی باز شد',
    dial_sent: 'شماره‌گیر روی گوشی باز شد',
    ringing_on: 'توقف زنگ',
    ringing_off: 'پیدا کردن گوشی',
    quick_sms_default: 'الان نمی‌توانم پاسخ دهم، بعداً تماس می‌گیرم.',
    call_missed: 'از دست رفته',
    call_in: 'ورودی',
    call_out: 'خروجی',
    call_rejected: 'رد شده',
    msg_btn: 'پیامک',
    call_short: 'تماس',
    open: 'باز کردن',
    show_folder: 'پوشه',
    reply: 'پاسخ',
    mute_app: 'بی‌صدا کردن',
    unmute: 'باصدا',
    dismiss: 'حذف',
    muted: 'بی‌صدا',
    reply_ph: 'پاسخ…',
    reply_sent: 'پاسخ ارسال شد',
    reply_failed: 'پاسخ ارسال نشد',
    allowed: 'مجاز',
    not_allowed: 'روی گوشی غیرفعال',
  },
};

function lang() {
  return S.st?.settings?.lang === 'fa' ? 'fa' : 'en';
}
function tr(key, vars) {
  let s = (I18N[lang()] && I18N[lang()][key]) || I18N.en[key] || key;
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.replace(`{${k}}`, v);
  return s;
}

/* ----------------------------------------------------------- Jalali dates */

const J_MONTHS = ['فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور', 'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند'];
const FA_DAYS = ['یکشنبه', 'دوشنبه', 'سه‌شنبه', 'چهارشنبه', 'پنج‌شنبه', 'جمعه', 'شنبه'];

function gregorianToJalali(gy, gm, gd) {
  const gdm = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334];
  const gy2 = gm > 2 ? gy + 1 : gy;
  let days = 355666 + 365 * gy + Math.floor((gy2 + 3) / 4) - Math.floor((gy2 + 99) / 100) + Math.floor((gy2 + 399) / 400) + gd + gdm[gm - 1];
  let jy = -1595 + 33 * Math.floor(days / 12053);
  days %= 12053;
  jy += 4 * Math.floor(days / 1461);
  days %= 1461;
  if (days > 365) { jy += Math.floor((days - 1) / 365); days = (days - 1) % 365; }
  const jm = days < 186 ? 1 + Math.floor(days / 31) : 7 + Math.floor((days - 186) / 30);
  const jd = 1 + (days < 186 ? days % 31 : (days - 186) % 30);
  return [jy, jm, jd];
}

const S = {
  st: null,
  view: 'sms',
  addingDevice: false,
  threads: [], more: false, filter: '', searchHits: null, smsCat: 'all',
  cur: null,            // {tid, address, name, items, more, pending, sub, isNew, loading}
  drawn: null,          // tracks current thread shell object
  drawnOnline: null,    // tracks online status of current composer shell
  contacts: [],
  bank: null, bankLoading: false,
  notifs: [],
  icons: {},
  replying: null,
  calls: [],
  photos: [], photosMore: false, thumbs: {}, lastCam: null,
  transfers: [],
  incomingCall: null,
};

/* ----------------------------------------------------------------- helpers */

const timeFmt = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' });
const dayFmt = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' });
const yearFmt = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
const weekFmt = new Intl.DateTimeFormat('en-GB', { weekday: 'long' });
const startOfDay = (ms) => { const d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime(); };

function dayLabel(ms) {
  const days = Math.round((startOfDay(Date.now()) - startOfDay(ms)) / 86400000);
  if (days <= 0) return tr('today');
  if (days === 1) return tr('yesterday');
  const d = new Date(ms);
  if (days < 7) return lang() === 'fa' ? FA_DAYS[d.getDay()] : weekFmt.format(ms);
  if (S.st?.settings?.jalali) {
    const [jy, jm, jd] = gregorianToJalali(d.getFullYear(), d.getMonth() + 1, d.getDate());
    const [cy] = gregorianToJalali(new Date().getFullYear(), new Date().getMonth() + 1, new Date().getDate());
    return jy === cy ? `${jd} ${J_MONTHS[jm - 1]}` : `${jd} ${J_MONTHS[jm - 1]} ${jy}`;
  }
  return d.getFullYear() === new Date().getFullYear() ? dayFmt.format(ms) : yearFmt.format(ms);
}
const listTime = (ms) => (startOfDay(ms) === startOfDay(Date.now()) ? timeFmt.format(ms) : dayLabel(ms));

function fmtSize(n) {
  if (!n || n < 1024) return `${n || 0} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / (1024 * 1024)).toFixed(1)} MB`;
}

function fmtDur(sec) {
  sec = Number(sec || 0);
  if (sec <= 0) return '';
  const m = Math.floor(sec / 60); const s = sec % 60;
  return m > 0 ? `${m}m ${s}s` : `${s}s`;
}

function addrKey(a) {
  const s = String(a || '').replace(/[۰-۹]/g, (d) => '۰۱۲۳۴۵۶۷۸۹'.indexOf(d));
  const digits = s.replace(/\D/g, '');
  return digits.length >= 7 && !/[a-z]/i.test(s) ? digits.slice(-10) : s.trim().toLowerCase();
}

const GSM7 = /^[A-Za-z0-9 \r\n@£$¥èéùìòÇØøÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ!"#¤%&'()*+,\-./:;<=>?¡ÄÖÑÜ§¿äöñüà^{}\\[~\]|€]*$/;
function smsParts(text) {
  if (!text) return 0;
  const [one, many] = GSM7.test(text) ? [160, 153] : [70, 67];
  return text.length <= one ? 1 : Math.ceil(text.length / many);
}

let flashTimer;
function flash(text) {
  const el = $('#flash');
  el.textContent = text;
  el.hidden = false;
  clearTimeout(flashTimer);
  flashTimer = setTimeout(() => { el.hidden = true; }, Math.max(2200, text.length * 65));
}

async function copyCode(code) {
  await api.copy(code);
  flash(tr('code_copied', { code }));
}

function effectiveDark() {
  const pref = S.st?.settings?.theme || 'auto';
  if (pref === 'dark') return true;
  if (pref === 'light') return false;
  return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
}

function applyTheme() {
  const dark = effectiveDark();
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  for (const btn of document.querySelectorAll('.theme-toggle')) {
    btn.textContent = dark ? '☀' : '☾';
    btn.title = dark ? 'Switch to Studio Light glass' : 'Switch to Obsidian Dark glass';
  }
}

function applyLocale() {
  applyTheme();
  const l = lang();
  document.documentElement.lang = l;
  document.documentElement.dir = l === 'fa' ? 'rtl' : 'ltr';
  for (const el of document.querySelectorAll('[data-i18n]')) {
    const k = el.dataset.i18n;
    const val = tr(k);
    if (val.includes('<b>')) el.innerHTML = val; else el.textContent = val;
  }
  for (const el of document.querySelectorAll('[data-i18n-title]')) {
    el.title = tr(el.dataset.i18nTitle);
  }
  $('#search').placeholder = tr('search_ph');
  $('#dial-input').placeholder = tr('dial_ph');
  $('#clip-input').placeholder = tr('clip_ph');
  const sp = $('#scratchpad');
  if (sp) sp.placeholder = tr('scratchpad_ph');
  const mk = $('#mirror-kbd-input');
  if (mk) mk.placeholder = tr('mirror_kbd_ph');
}

/* ----------------------------------------------------------- granular UI */

function go(view) {
  S.view = view;
  renderChrome();
  if (view === 'sms') { renderThreads(); renderThreadShell(); }
  if (view === 'bank') loadBank();
  if (view === 'notifs') loadNotifs();
  if (view === 'calls') loadCalls();
  if (view === 'photos') { renderCamBanner(); loadPhotos(); }
  if (view === 'files') loadTransfers();
  if (view === 'settings') renderSettings();
}

/** Updates ONLY sidebar chrome, counters, status, media bar & OTP pill — NEVER destroys #thread DOM! */
function renderChrome() {
  const st = S.st;
  if (!st) return;
  applyLocale();
  document.body.classList.remove('booting');

  const showPair = !st.paired || S.addingDevice;
  $('#pair').hidden = !showPair;
  $('#shell').hidden = showPair;
  $('#pair-cancel-wrap').hidden = !st.paired;
  if (showPair) { renderPair(); return; }

  for (const b of document.querySelectorAll('.nav-pill')) {
    const on = b.dataset.go === S.view;
    const tone = b.dataset.tone || 'blue';
    b.classList.toggle('on', on);
    b.classList.toggle('lg-lit', on);
    b.classList.toggle(`lg-${tone}`, on);
  }
  for (const v of ['sms', 'bank', 'notifs', 'calls', 'photos', 'mirror', 'files', 'settings']) {
    $(`#view-${v}`).hidden = v !== S.view;
  }

  $('#snooze-bar').hidden = !st.snoozed;
  $('#toggle-snooze').textContent = st.snoozed ? tr('snooze_off') : tr('snooze_1h');

  // Recent OTP pill
  const otps = st.otps || [];
  const pill = $('#otp-pill');
  if (otps.length) {
    pill.hidden = false;
    pill.dataset.code = otps[0].code;
    $('#otp-pill-btn').textContent = otps[0].code;
  } else {
    pill.hidden = true;
    delete pill.dataset.code;
  }

  // Media widget
  const media = st.media || {};
  const mcard = $('#media-card');
  if (st.connected && media.active && media.title) {
    mcard.hidden = false;
    $('#media-title').textContent = media.title;
    $('#media-artist').textContent = [media.artist, media.app].filter(Boolean).join(' · ');
    $('#media-play').textContent = media.playing ? '⏸' : '▶';
  } else {
    mcard.hidden = true;
  }

  // Device status
  const info = st.info || {};
  $('#dev-name').textContent = st.name || 'Phone';
  const trBadge = $('#dev-transport');
  if (st.connected && st.transport) {
    trBadge.hidden = false;
    trBadge.textContent = st.transport.toUpperCase();
  } else {
    trBadge.hidden = true;
  }
  $('#dev-dot').className = 'dot ' + (st.connected ? 'on' : 'seek');
  $('#dev-line').textContent = st.connected
    ? (info.battery >= 0 ? `${info.charging ? tr('charging') : tr('connected')} · ${info.battery}%` : tr('connected'))
    : tr('searching');
  const battWrap = $('#dev-batt-wrap');
  const battBar = $('#dev-batt-bar');
  if (st.connected && info.battery >= 0) {
    battWrap.hidden = false;
    battBar.style.width = `${Math.max(4, Math.min(100, info.battery))}%`;
    battBar.style.background = info.battery <= 15 && !info.charging
      ? 'linear-gradient(90deg, #FF3B30, #FF6B5B)'
      : 'linear-gradient(90deg, #2ED573, #5CA4FF)';
  } else {
    battWrap.hidden = true;
  }
  const sub = $('#dev-sub');
  if (st.connected && (st.latency_ms >= 0 || info.privacy)) {
    sub.hidden = false;
    const parts = [];
    if (st.latency_ms >= 0) parts.push(`${st.latency_ms} ms`);
    if (info.privacy) parts.push('Privacy ON');
    sub.textContent = parts.join(' · ');
  } else {
    sub.hidden = true;
  }

  const unread = S.threads.reduce((n, t) => n + (t.unread ? 1 : 0), 0);
  $('#count-sms').textContent = unread || '';
  $('#count-notifs').textContent = S.notifs.length || '';
  const activeXfers = S.transfers.filter((x) => x.state === 'sending' || x.state === 'receiving').length;
  $('#count-files').textContent = activeXfers || '';

  const perms = info.perms || {};
  $('#sms-perm').hidden = !(st.connected && perms.sms === false);
  $('#notif-perm').hidden = !(st.connected && perms.notif === false);
  $('#calls-perm').hidden = !(st.connected && perms.calls === false);
  $('#photos-perm').hidden = !(st.connected && perms.photos === false);
  const ctrlPerm = $('#ctrl-perm');
  if (ctrlPerm) ctrlPerm.hidden = !(st.connected && perms.control === false);

  // Sync Auto-Sync Photos button
  const autoSync = !!st.settings?.auto_sync_photos;
  const syncBtn = $('#toggle-auto-sync');
  if (syncBtn) {
    syncBtn.textContent = autoSync ? tr('auto_sync_on') : tr('auto_sync_off');
    syncBtn.classList.toggle('lg-lit', autoSync);
    syncBtn.classList.toggle('lg-green', autoSync);
  }

  // Sync Screen Mirror + Phone Quick Controls + Shared Scratchpad (#5 & #12)
  const scrcpyBtn = $('#scrcpy-btn');
  if (scrcpyBtn) scrcpyBtn.hidden = !st.has_scrcpy;
  const mBtn = $('#mirror-toggle');
  if (mBtn) {
    const active = !!st.mirroring && !!st.connected;
    mBtn.textContent = active ? tr('mirror_stop') : tr('mirror_start');
    mBtn.classList.toggle('lg-red', active);
    mBtn.classList.toggle('lg-blue', !active);
    mBtn.disabled = !st.connected;
  }
  if (!st.mirroring || !st.connected) {
    const mc = $('#mirror-canvas');
    const me = $('#mirror-empty');
    if (mc) mc.hidden = true;
    if (me) me.hidden = false;
  }
  for (const nb of document.querySelectorAll('.nav-act-btn, [data-ctrl-key], #mirror-kbd-send')) {
    nb.disabled = !st.connected;
  }
  const mki = $('#mirror-kbd-input');
  if (mki) mki.disabled = !st.connected;

  const ringer = info.ringer || 'normal';
  for (const rb of document.querySelectorAll('.ringer-btn')) {
    const mode = rb.dataset.ringer;
    const on = !!st.connected && mode === ringer;
    rb.classList.toggle('lg-lit', on);
    rb.classList.toggle('lg-blue', on && mode === 'normal');
    rb.classList.toggle('lg-amber', on && mode === 'vibrate');
    rb.classList.toggle('lg-red', on && mode === 'silent');
    rb.disabled = !st.connected;
  }
  const vm = $('#vol-media');
  if (vm) {
    const maxM = Math.max(1, Number(info.vol_media_max || 15));
    const valM = Math.max(0, Math.min(maxM, Number(info.vol_media ?? 0)));
    vm.max = String(maxM);
    vm.disabled = !st.connected;
    if (document.activeElement !== vm) {
      vm.value = String(valM);
      $('#vol-media-val').textContent = `${Math.round((valM / maxM) * 100)}%`;
    }
  }
  const vr = $('#vol-ring');
  if (vr) {
    const maxR = Math.max(1, Number(info.vol_ring_max || 7));
    const valR = Math.max(0, Math.min(maxR, Number(info.vol_ring ?? 0)));
    vr.max = String(maxR);
    vr.disabled = !st.connected;
    if (document.activeElement !== vr) {
      vr.value = String(valR);
      $('#vol-ring-val').textContent = `${Math.round((valR / maxR) * 100)}%`;
    }
  }
  const sp = $('#scratchpad');
  if (sp && document.activeElement !== sp) {
    const want = st.settings?.scratchpad || '';
    if (sp.value !== want) sp.value = want;
  }

  // Sync composer online/offline without nuking draft!
  if (S.view === 'sms' && S.drawn === S.cur && S.drawnOnline !== st.connected) {
    const ta = $('#compose-text');
    if (ta) {
      ta.disabled = !st.connected;
      ta.placeholder = st.connected ? tr('msg_ph') : tr('offline_ph');
      syncComposer();
    }
    S.drawnOnline = st.connected;
  }
}

/* ----------------------------------------------------------------- pairing */

let pairBusy = false;
async function renderPair() {
  $('#pair-pc').textContent = S.st.pc || '';
  if (S.st.pairing || pairBusy) return;
  pairBusy = true;
  try {
    const res = await api.pair_start();
    const failed = !res || res.error;
    $('#pair-error').hidden = !failed;
    $('#pair-wait').hidden = !!failed;
    if (failed) { $('#qr').innerHTML = ''; $('#pair-ip').textContent = '—'; return; }
    $('#pair-ip').textContent = res.hosts.join('   ');
    drawQr(res.matrix);
    S.st.pairing = true;
  } finally {
    pairBusy = false;
  }
}

function drawQr(rows) {
  const n = rows.length;
  let path = '';
  rows.forEach((row, y) => {
    for (let x = 0; x < n; x++) if (row[x] === '1') path += `M${x} ${y}h1v1h-1z`;
  });
  $('#qr').innerHTML =
    `<svg viewBox="0 0 ${n} ${n}" shape-rendering="crispEdges"><path d="${path}" fill="#1B1A17"/></svg>`;
}

/* ----------------------------------------------------------- conversations */

async function loadThreads(append = false) {
  if (!S.st?.connected) return;
  const before = append && S.threads.length ? S.threads[S.threads.length - 1].date : 0;
  const res = await api.threads(before);
  if (!res || res.error) return;
  const items = res.items || [];
  if (append) {
    const have = new Set(S.threads.map((t) => t.tid));
    S.threads.push(...items.filter((t) => !have.has(t.tid)));
  } else {
    S.threads = items;
  }
  S.more = !!res.more;
  if (S.cur?.isNew) adoptNewThread();
  renderChrome();
  if (S.view === 'sms') renderThreads();
}

let searchTimer = null;
function onSearchInput(val) {
  S.filter = val;
  S.searchHits = null;
  renderThreads();
  clearTimeout(searchTimer);
  const q = val.trim();
  if (q.length >= 2 && S.st?.connected) {
    searchTimer = setTimeout(async () => {
      const res = await api.search_sms(q);
      if (S.filter.trim() !== q) return;
      if (res && Array.isArray(res.items)) {
        S.searchHits = res.items;
        renderThreads();
      }
    }, 260);
  }
}

function renderThreads() {
  for (const b of document.querySelectorAll('#sms-cats .cat-pill')) {
    b.classList.toggle('on', b.dataset.cat === S.smsCat);
  }
  const q = S.filter.trim().toLowerCase();
  let rows;
  if (!q) {
    rows = S.threads;
  } else {
    const local = S.threads.filter((t) =>
      (t.name || '').toLowerCase().includes(q)
      || (t.address || '').toLowerCase().includes(q)
      || (t.body || '').toLowerCase().includes(q));
    if (S.searchHits) {
      const seen = new Set(local.map((t) => t.tid));
      rows = [...local, ...S.searchHits.filter((t) => !seen.has(t.tid))];
    } else {
      rows = local;
    }
  }
  if (S.smsCat !== 'all') {
    rows = rows.filter((t) => (t.cat || 'personal') === S.smsCat);
  }
  const box = $('#threads');
  if (!rows.length) {
    box.innerHTML = `<p class="empty">${(q || S.smsCat !== 'all') ? tr('nothing_found')
      : S.st?.connected ? tr('no_messages') : tr('offline_msgs')}</p>`;
    return;
  }
  box.innerHTML = rows.map((t) => `
    <button class="thread-row${t.unread ? ' unread' : ''}${S.cur && S.cur.tid === t.tid ? ' on' : ''}" data-tid="${esc(t.tid)}">
      <span class="who" dir="auto">${esc(t.name || t.address)}</span>
      <span class="when">${esc(listTime(t.date))}</span>
      <span class="snip" dir="auto">${t.type === 1 ? '' : `<bdi>${esc(tr('you_prefix'))}</bdi>`}<bdi>${esc((t.body || '').slice(0, 120))}</bdi></span>
    </button>`).join('')
    + (S.more && !q && S.smsCat === 'all' ? `<button class="more-row" id="more-threads">${esc(tr('older_convs'))}</button>` : '');
}

function openThread(t) {
  S.cur = { tid: t.tid, address: t.address, name: t.name || '', items: [], more: false, pending: [], sub: t.sub ?? -1, loading: true };
  if (t.unread) {
    t.unread = 0;
    api.mark_read(t.tid, t.date || Date.now());
  }
  renderChrome();
  renderThreads();
  renderThreadShell();
  loadMessages();
  $('#compose-text')?.focus();
}

function newThread(address = '') {
  S.cur = { tid: null, address, name: '', items: [], more: false, pending: [], sub: -1, isNew: true };
  S.view = 'sms';
  S.contacts = [];
  renderChrome();
  renderThreads();
  renderThreadShell();
  ($('#new-address') || $('#compose-text'))?.focus();
}

function adoptNewThread() {
  const key = addrKey(S.cur.address);
  const hit = key && S.threads.find((t) => addrKey(t.address) === key);
  if (hit && S.cur.pending.every((p) => p.state !== 'sending')) {
    const pending = S.cur.pending.filter((p) => p.state === 'failed');
    openThread(hit);
    S.cur.pending = pending;
    renderMessagesOnly(true);
  }
}

function openByAddress(address, name = '') {
  const key = addrKey(address);
  const hit = S.threads.find((t) => addrKey(t.address) === key);
  S.view = 'sms';
  if (hit) openThread(hit);
  else { newThread(address); if (name && S.cur) S.cur.name = name; }
}

async function loadMessages(older = false) {
  const cur = S.cur;
  if (!cur || cur.tid == null || !S.st?.connected) return;
  const before = older && cur.items.length ? cur.items[0].date : 0;
  const res = await api.messages(cur.tid, before);
  if (S.cur !== cur) return;
  cur.loading = false;
  if (!res || res.error) { renderMessagesOnly(false); return; }
  const items = (res.items || []).slice().sort((a, b) => a.date - b.date);
  const box = $('.messages');
  const stick = !box || box.scrollHeight - box.scrollTop - box.clientHeight < 90;
  if (older) {
    const height = box ? box.scrollHeight : 0;
    cur.items = [...items, ...cur.items];
    cur.more = !!res.more;
    renderMessagesOnly(false);
    const now = $('.messages');
    if (now) now.scrollTop = now.scrollHeight - height;
    return;
  }
  const oldest = items.length ? items[0].date : Infinity;
  const kept = cur.items.filter((m) => m.date < oldest);
  if (!kept.length) cur.more = !!res.more;
  cur.items = [...kept, ...items];
  cur.pending = cur.pending.filter((p) => p.state !== 'sent');
  const last = items[items.length - 1];
  if (last) {
    if (cur.sub < 0 && last.sub >= 0) cur.sub = last.sub;
    api.mark_read(cur.tid, last.date);
  }
  renderMessagesOnly(stick);
  syncComposer();
}

/** Builds the outer thread shell ONLY when switching conversations (never clobbers draft or IME!). */
function renderThreadShell() {
  const pane = $('#thread');
  const cur = S.cur;
  if (!cur) {
    S.drawn = null;
    S.drawnOnline = null;
    pane.innerHTML = `<p class="thread-blank">${esc(tr('pick_conv'))}</p>`;
    return;
  }
  if (S.drawn === cur) {
    renderMessagesOnly(false);
    return;
  }
  const sims = (S.st?.info && S.st.info.sims) || [];
  const online = !!S.st?.connected;
  let head = '<header class="thread-head">';
  if (cur.isNew) {
    head += `<input id="new-address" inputmode="text" placeholder="${esc(tr('recipient_ph'))}" value="${esc(cur.address)}" autocomplete="off" dir="auto">`;
    head += '<div id="contact-pop" class="contact-pop" hidden></div>';
  } else {
    head += `<h2 dir="auto">${esc(cur.name || cur.address)}</h2>`;
    if (cur.name) head += `<span class="num">${esc(cur.address)}</span>`;
    head += '<span class="head-spacer"></span>';
    if (cur.address) head += `<button class="lg-btn sm" data-dial="${esc(cur.address)}">${esc(tr('call_short'))}</button>`;
  }
  head += '</header>';

  pane.innerHTML = `${head}<div class="messages"></div><footer class="composer">
    <div class="composer-row">
      <textarea id="compose-text" rows="1" dir="auto" placeholder="${esc(online ? tr('msg_ph') : tr('offline_ph'))}" ${online ? '' : 'disabled'}></textarea>
      <button class="send" id="compose-send" disabled>${esc(tr('send'))}</button>
    </div>
    <div class="composer-foot">
      ${sims.length > 1 ? `<span class="sims">${sims.map((s) => `<button data-sim="${esc(s.id)}" dir="auto">${esc(s.label || 'SIM ' + (s.slot + 1))}</button>`).join('')}</span>` : ''}
      <span id="compose-count"></span>
    </div></footer>`;
  S.drawn = cur;
  S.drawnOnline = online;
  renderMessagesOnly(true);
  syncComposer();
}

/** Updates ONLY the message bubbles inside .messages — composer & selection stay intact! */
function renderMessagesOnly(scrollDown = true) {
  const cur = S.cur;
  const box = $('.messages');
  if (!cur || !box) return;
  const prevScroll = box.scrollTop;
  let html = '';
  if (cur.more) html += `<button class="more-row" id="older">${esc(tr('older_msgs'))}</button>`;
  if (cur.loading) html += '<p class="empty">…</p>';

  let prevDay = 0; let prev = null;
  const bubble = (m, cls, meta) => {
    const day = startOfDay(m.date);
    if (day !== prevDay) { html += `<div class="day">${esc(dayLabel(m.date))}</div>`; prevDay = day; prev = null; }
    const out = m.type !== 1;
    const tight = prev && prev.out === out && m.date - prev.date < 120000;
    html += `<div class="msg ${out ? 'out' : 'in'}${tight ? ' tight' : ''} ${cls}">
      <div class="bubble" dir="auto">${esc(m.body)}</div>
      ${m.code ? `<button class="code-chip" data-code="${esc(m.code)}">${esc(tr('copy_code'))} ${esc(m.code)}</button>` : ''}
      <span class="meta">${meta}</span></div>`;
    prev = { out, date: m.date };
  };
  for (const m of cur.items) {
    bubble(m, m.type === 5 ? 'failed' : '', m.type === 5 ? esc(tr('not_sent')) : esc(timeFmt.format(m.date)));
  }
  cur.pending.forEach((p, i) => {
    if (p.state === 'sent') return;
    bubble({ ...p, type: 2 }, p.state, p.state === 'sending' ? esc(tr('sending'))
      : `${esc(tr('not_sent'))} · <button class="link" data-retry="${i}">${esc(tr('retry'))}</button>`);
  });
  box.innerHTML = html;
  box.scrollTop = scrollDown ? box.scrollHeight : prevScroll;
}

let contactTimer = null;
function queryContacts(q) {
  clearTimeout(contactTimer);
  const pop = $('#contact-pop');
  if (!pop || !S.st?.connected) return;
  const needle = (q || '').trim();
  if (!needle) { pop.hidden = true; return; }
  contactTimer = setTimeout(async () => {
    const res = await api.contacts(needle);
    if (!pop.isConnected) return;
    const items = (res && res.items) || [];
    if (!items.length) { pop.hidden = true; return; }
    pop.innerHTML = items.slice(0, 12).map((c) => `
      <button class="contact-item" data-pick-num="${esc(c.number)}" data-pick-name="${esc(c.name)}">
        <strong dir="auto">${esc(c.name)}</strong><span>${esc(c.number)}</span>
      </button>`).join('');
    pop.hidden = false;
  }, 160);
}

function currentSim() {
  const sims = (S.st?.info && S.st.info.sims) || [];
  if (sims.length < 2) return -1;
  if (sims.some((s) => s.id === S.cur.sub)) return S.cur.sub;
  const def = S.st.info.default_sim;
  return sims.some((s) => s.id === def) ? def : sims[0].id;
}

function syncComposer() {
  const text = $('#compose-text');
  if (!text) return;
  text.style.height = 'auto';
  text.style.height = Math.min(text.scrollHeight, 150) + 'px';
  const parts = smsParts(text.value);
  $('#compose-count').textContent = parts > 1 ? `${parts} SMS` : '';
  $('#compose-send').disabled = !text.value.trim() || !S.st?.connected;
  const sim = currentSim();
  for (const b of document.querySelectorAll('.sims button')) b.classList.toggle('on', Number(b.dataset.sim) === sim);
}

async function sendCurrent(retry) {
  const cur = S.cur;
  if (!cur || !S.st?.connected) return;
  let entry = retry;
  if (!entry) {
    const text = $('#compose-text');
    const body = text.value.trim();
    if (cur.isNew) cur.address = ($('#new-address')?.value || '').trim();
    if (!cur.address) { $('#new-address')?.focus(); return; }
    if (!body) return;
    entry = { body, date: Date.now(), state: 'sending' };
    cur.pending.push(entry);
    text.value = '';
    syncComposer();
  } else {
    entry.state = 'sending';
    entry.date = Date.now();
  }
  renderMessagesOnly(true);
  $('#compose-text')?.focus();
  const res = await api.send_sms(cur.address, entry.body, currentSim());
  entry.state = res && res.ok ? 'sent' : 'failed';
  if (S.cur === cur) {
    if (entry.state === 'sent') { loadThreads(); loadMessages(); } else renderMessagesOnly(true);
  }
}

/* ---------------------------------------------------------- bank dashboard */

function fmtMoney(toman) {
  const n = Math.round(Number(toman || 0));
  const loc = lang() === 'fa' ? 'fa-IR' : 'en-US';
  return `${n.toLocaleString(loc)} ${tr('toman')}`;
}

async function loadBank() {
  if (!S.st?.connected) { S.bank = null; renderBank(); return; }
  S.bankLoading = true;
  renderBank();
  const res = await api.bank_summary();
  S.bankLoading = false;
  if (res && !res.error) S.bank = res;
  if (S.view === 'bank') renderBank();
}

function renderBank() {
  const box = $('#bank-body');
  if (!box) return;
  if (!S.st?.connected) {
    box.innerHTML = `<p class="empty">${esc(tr('offline_ph'))}</p>`;
    return;
  }
  if (S.bankLoading && !S.bank) {
    box.innerHTML = `<p class="empty">${esc(tr('bank_loading'))}</p>`;
    return;
  }
  const b = S.bank;
  if (!b || (!b.accounts?.length && !b.transactions?.length)) {
    box.innerHTML = `<p class="empty">${esc(tr('bank_empty'))}</p>`;
    return;
  }
  const fa = lang() === 'fa';
  const accts = b.accounts || [];
  const daily = b.daily || [];
  const txs = b.transactions || [];
  const maxDay = Math.max(1, ...daily.map((d) => Math.max(Number(d.in || 0), Number(d.out || 0))));

  box.innerHTML = `
    <div class="bank-kpis">
      <div class="kpi-card lg-card">
        <div class="kpi-lbl">${esc(tr('total_balance'))}</div>
        <div class="kpi-val">${esc(fmtMoney(b.total_balance))}</div>
        <div class="kpi-sub">${esc(accts.length)} ${esc(tr('bank_accounts'))}</div>
      </div>
      <div class="kpi-card lg-card">
        <div class="kpi-lbl">${esc(tr('today_flow'))}</div>
        <div class="kpi-val kpi-in">+${esc(fmtMoney(b.today_in))}</div>
        <div class="kpi-sub kpi-out">−${esc(fmtMoney(b.today_out))}</div>
      </div>
      <div class="kpi-card lg-card">
        <div class="kpi-lbl">${esc(tr('month_flow'))}</div>
        <div class="kpi-val kpi-in">+${esc(fmtMoney(b.month_in))}</div>
        <div class="kpi-sub kpi-out">−${esc(fmtMoney(b.month_out))}</div>
      </div>
    </div>

    <div class="bank-grid">
      <div class="bank-panel lg-tray">
        <div class="bank-panel-title">${esc(tr('bank_accounts'))}</div>
        ${accts.length ? accts.map((a) => `
          <div class="acct-row">
            <div>
              <div class="acct-name" dir="auto">${esc(fa ? (a.bank_fa || a.bank) : a.bank)}</div>
              <div class="acct-meta">${a.card ? `•••• ${esc(a.card)} · ` : ''}${a.date ? esc(listTime(a.date)) : ''}</div>
            </div>
            <div class="acct-bal">${esc(fmtMoney(a.balance))}</div>
          </div>`).join('') : `<p class="empty">${esc(tr('bank_empty'))}</p>`}
      </div>

      <div class="bank-panel lg-tray">
        <div class="bank-panel-title">${esc(tr('bank_7d'))}</div>
        <div class="bank-bars">
          ${daily.map((d) => {
            const hIn = d.in > 0 ? Math.max(8, Math.round((d.in / maxDay) * 100)) : 4;
            const hOut = d.out > 0 ? Math.max(8, Math.round((d.out / maxDay) * 100)) : 4;
            const tip = `${d.label}: +${fmtMoney(d.in)} / −${fmtMoney(d.out)}`;
            return `<div class="bbar-col" title="${esc(tip)}">
              <div class="bbar-pair">
                <i class="in" style="height:${hIn}%"></i>
                <i class="out" style="height:${hOut}%"></i>
              </div>
              <span class="bbar-lbl">${esc(d.label)}</span>
            </div>`;
          }).join('')}
        </div>
      </div>
    </div>

    <div class="bank-panel lg-tray">
      <div class="bank-panel-title">${esc(tr('bank_txs'))}</div>
      <div class="tx-list">
        ${txs.map((tx) => {
          const sign = tx.type === 'in' ? '+' : (tx.type === 'out' ? '−' : '');
          const amtText = tx.amount > 0 ? `${sign}${fmtMoney(tx.amount)}` : (tx.balance != null ? fmtMoney(tx.balance) : '');
          return `<div class="tx-row">
            <div class="tx-main">
              <div class="tx-top">
                <span class="tx-bank" dir="auto">${esc(fa ? (tx.bank_fa || tx.bank) : tx.bank)}</span>
                <span class="tx-date">${tx.date ? esc(listTime(tx.date)) : ''}</span>
                ${tx.iban ? `<button class="lg-btn sm" data-copy-text="${esc(tx.iban)}">${esc(tr('copy_iban'))}</button>` : ''}
              </div>
              <div class="tx-snip" dir="auto">${esc(tx.snippet || '')}</div>
            </div>
            <div class="tx-amt ${esc(tx.type)}">${esc(amtText)}</div>
          </div>`;
        }).join('')}
      </div>
    </div>`;
}

/* ----------------------------------------------------------- notifications */

async function loadNotifs() {
  const items = await api.notifs();
  S.notifs = (items || []).slice().sort((a, b) => (b.time || 0) - (a.time || 0));
  for (const n of S.notifs) wantIcon(n.pkg);
  renderChrome();
  if (S.view === 'notifs') renderNotifs();
}

async function wantIcon(pkg, force) {
  if (!pkg || (pkg in S.icons && !force)) return;
  S.icons[pkg] = S.icons[pkg] || null;
  const url = await api.icon(pkg);
  if (url) { S.icons[pkg] = url; if (S.view === 'notifs') renderNotifs(); }
}

function renderNotifs() {
  const box = $('#notifs');
  $('#clear-notifs').hidden = !S.notifs.length;
  if (S.replying && document.activeElement?.closest('.notif .reply')) return;
  if (!S.notifs.length) {
    box.innerHTML = `<p class="empty">${esc(S.st?.connected ? tr('no_notifs') : tr('offline_ph'))}</p>`;
    return;
  }
  const muted = new Set(S.st.settings.muted_apps || []);
  box.innerHTML = S.notifs.map((n) => {
    const icon = S.icons[n.pkg];
    const open = S.replying === n.key;
    const extraActs = (n.actions || []).slice(0, 3);
    return `<article class="notif${open ? ' replying' : ''}" data-key="${esc(n.key)}" data-pkg="${esc(n.pkg)}">
      ${icon ? `<img class="app-ic" src="${icon}" alt="">` : `<span class="noicon">${esc((n.app || n.pkg || '?').trim().charAt(0).toUpperCase())}</span>`}
      <div>
        <div class="app">${esc(n.app || n.pkg)} · ${esc(listTime(n.time || Date.now()))}${muted.has(n.pkg) ? ` · ${esc(tr('muted'))}` : ''}</div>
        ${n.title ? `<div class="title" dir="auto">${esc(n.title)}</div>` : ''}
        ${n.text ? `<div class="text" dir="auto">${esc(n.text)}</div>` : ''}
        ${n.img ? `<img class="notif-img" src="data:image/jpeg;base64,${esc(n.img)}" alt="">` : ''}
        ${(n.code || extraActs.length) ? `<div class="notif-extra-acts">
          ${n.code ? `<button class="code-chip" data-code="${esc(n.code)}">${esc(tr('copy_code'))} ${esc(n.code)}</button>` : ''}
          ${extraActs.map((a) => `<button class="lg-btn sm" data-nact="${esc(a.i)}">${esc(a.label)}</button>`).join('')}
        </div>` : ''}
      </div>
      <div class="acts">
        ${n.reply ? `<button data-act="reply">${esc(tr('reply'))}</button>` : ''}
        <button data-act="mute">${esc(muted.has(n.pkg) ? tr('unmute') : tr('mute_app'))}</button>
        <button data-act="dismiss">${esc(tr('dismiss'))}</button>
      </div>
      ${open ? `<form class="reply"><input dir="auto" placeholder="${esc(tr('reply_ph'))}" autocomplete="off"><button class="lg-btn sm lg-lit lg-blue">${esc(tr('send'))}</button></form>` : ''}
    </article>`;
  }).join('');
  if (S.replying) $('.notif .reply input')?.focus();
}

/* ------------------------------------------------------------------- calls */

async function loadCalls() {
  if (!S.st?.connected) { renderCalls(); return; }
  const res = await api.calls(40);
  if (res && Array.isArray(res.items)) S.calls = res.items;
  renderCalls();
}

function renderCalls() {
  const box = $('#calls-list');
  if (!S.calls.length) {
    box.innerHTML = `<p class="empty">${esc(S.st?.connected ? tr('no_calls') : tr('offline_ph'))}</p>`;
    return;
  }
  const labels = { missed: tr('call_missed'), in: tr('call_in'), out: tr('call_out'), rejected: tr('call_rejected') };
  box.innerHTML = S.calls.map((c) => `
    <div class="call-row">
      <div class="call-info">
        <div class="call-name" dir="auto">${esc(c.name || c.number || 'Unknown')}</div>
        <div class="call-meta">
          <span class="call-type ${esc(c.type)}">${esc(labels[c.type] || c.type)}</span>
          ${c.name && c.number ? `${esc(c.number)} · ` : ''}${esc(listTime(c.date))}${c.duration ? ` · ${esc(fmtDur(c.duration))}` : ''}
        </div>
      </div>
      ${c.number ? `<div class="call-row-acts">
        <button class="lg-btn sm" data-msg-addr="${esc(c.number)}" data-msg-name="${esc(c.name || '')}">${esc(tr('msg_btn'))}</button>
        <button class="lg-btn sm lg-lit lg-green" data-dial="${esc(c.number)}">${esc(tr('call_short'))}</button>
      </div>` : ''}
    </div>`).join('');
}

/* ------------------------------------------------------------------ photos */

function renderCamBanner() {
  const el = $('#cam-banner');
  if (!el) return;
  const c = S.lastCam;
  if (!c) { el.hidden = true; el.innerHTML = ''; return; }
  el.hidden = false;
  el.innerHTML = `
    ${c.preview ? `<img src="${c.preview}" alt="">` : ''}
    <div class="cam-banner-info">
      <div style="font-weight:600;font-size:13.5px">${esc(tr('cam_ready'))}</div>
      <div class="quiet" style="font-size:12px">${esc(c.name || '')} · ${esc(c.copied ? tr('cam_copied') : tr('cam_saved'))}</div>
    </div>
    ${c.path ? `<button class="lg-btn sm lg-lit lg-violet" data-open-file="${esc(c.path)}">${esc(tr('open'))}</button>` : ''}
    ${c.path ? `<button class="lg-btn sm" data-reveal-file="${esc(c.path)}">${esc(tr('show_folder'))}</button>` : ''}
    <button class="lg-btn sm" id="cam-banner-close">${esc(tr('dismiss_btn'))}</button>`;
}

async function loadPhotos(append = false) {
  if (!S.st?.connected) { renderPhotos(); return; }
  const offset = append ? S.photos.length : 0;
  const res = await api.photos(24, offset);
  if (!res || res.error) { renderPhotos(); return; }
  const items = res.items || [];
  S.photos = append ? [...S.photos, ...items] : items;
  S.photosMore = !!res.more;
  renderPhotos();
  // Fetch thumbnails smoothly in batches of 4
  const queue = items.filter((p) => !(p.id in S.thumbs));
  let idx = 0;
  async function worker() {
    while (idx < queue.length && S.view === 'photos') {
      const p = queue[idx++];
      if (p.id in S.thumbs) continue;
      S.thumbs[p.id] = null;
      const t = await api.photo_thumb(p.id);
      if (t && t.jpg) {
        S.thumbs[p.id] = `data:image/jpeg;base64,${t.jpg}`;
        const img = $(`.photo-tile[data-pid="${p.id}"] img`);
        if (img) img.src = S.thumbs[p.id];
      }
    }
  }
  for (let i = 0; i < 4; i++) worker();
}

function renderPhotos() {
  const grid = $('#photos-grid');
  if (!S.photos.length) {
    grid.innerHTML = `<p class="empty">${esc(S.st?.connected ? tr('no_photos') : tr('offline_ph'))}</p>`;
    return;
  }
  grid.innerHTML = S.photos.map((p) => `
    <div class="photo-tile" data-pid="${esc(p.id)}" title="${esc(p.name)} (${esc(fmtSize(p.size))})">
      ${S.thumbs[p.id] ? `<img src="${S.thumbs[p.id]}" alt="">` : '<img src="" alt="">'}
      <div class="photo-bar">
        <button data-photo-copy="${esc(p.id)}">${esc(tr('copy_img'))}</button>
        <button data-photo-save="${esc(p.id)}">${esc(tr('save_img'))}</button>
      </div>
    </div>`).join('')
    + (S.photosMore ? `<div class="photo-more"><button class="lg-btn" id="more-photos">${esc(tr('load_more'))}</button></div>` : '');
}

/* ------------------------------------------------------------------- files */

async function loadTransfers() {
  const list = await api.transfers();
  S.transfers = (list || []).slice().reverse();
  renderTransfers();
}

function renderTransfers() {
  const box = $('#transfers-list');
  if (!S.transfers.length) {
    box.innerHTML = `<p class="empty">${esc(tr('no_transfers'))}</p>`;
    return;
  }
  box.innerHTML = S.transfers.map((x) => {
    const pct = x.size > 0 ? Math.min(100, Math.round((x.done / x.size) * 100)) : (x.state === 'done' ? 100 : 0);
    const arrow = x.dir === 'in' ? '↓' : '↑';
    return `<div class="xfer-row">
      <div class="xfer-main">
        <div class="xfer-name" dir="auto">${arrow} ${esc(x.name)}</div>
        <div class="xfer-meta">${esc(fmtSize(x.done))} / ${esc(fmtSize(x.size))} · ${esc(x.state)}</div>
        ${(x.state === 'sending' || x.state === 'receiving') ? `<div class="xfer-bar"><i style="width:${pct}%"></i></div>` : ''}
      </div>
      ${(x.dir === 'in' && x.state === 'done' && x.path) ? `<div class="xfer-acts">
        <button class="lg-btn sm lg-lit lg-amber" data-open-file="${esc(x.path)}">${esc(tr('open'))}</button>
        <button class="lg-btn sm" data-reveal-file="${esc(x.path)}">${esc(tr('show_folder'))}</button>
      </div>` : ''}
    </div>`;
  }).join('');
}

/* ---------------------------------------------------------------- settings */

function renderSettings() {
  const st = S.st; const set = st.settings; const info = st.info || {}; const perms = info.perms || {};
  const fa = lang() === 'fa';
  const toggle = (key, label, hint) => `
    <div class="set-row"><div><div class="label">${label}</div><div class="hint">${hint}</div></div>
    <button class="switch" role="switch" aria-checked="${!!set[key]}" data-set="${key}" aria-label="${label}"></button></div>`;
  const perm = (ok, label) => `<div class="set-row"><div class="label">${label}</div>
    <span class="perm${ok ? '' : ' off'}">${esc(ok ? tr('allowed') : tr('not_allowed'))}</span></div>`;
  const group = (title, body) => `<h3>${title}</h3><div class="set-group lg-tray">${body}</div>`;

  const themeVal = set.theme || 'auto';
  let html = group(
    fa ? 'ظاهر و زبان' : 'Appearance & language',
    `<div class="set-row"><div><div class="label">${fa ? 'تم شیشه‌ای (Liquid Glass)' : 'Liquid Glass theme'}</div>
      <div class="hint">${fa ? 'شیشه سرامیکی روشن یا شیشه دودی تیره (مطابق ویندوز یا دستی)' : 'Studio Light Ceramic or Obsidian Smoked Glass'}</div></div>
      <select id="set-theme">
        <option value="auto"${themeVal === 'auto' ? ' selected' : ''}>${fa ? 'خودکار (ویندوز)' : 'Auto (Windows)'}</option>
        <option value="light"${themeVal === 'light' ? ' selected' : ''}>${fa ? 'روشن سرامیکی' : 'Studio Light'}</option>
        <option value="dark"${themeVal === 'dark' ? ' selected' : ''}>${fa ? 'تیره شیشه‌ای' : 'Obsidian Dark'}</option>
      </select></div>
    <div class="set-row"><div><div class="label">${fa ? 'زبان رابط کاربری' : 'Interface language'}</div>
      <div class="hint">${fa ? 'فارسی (راست‌چین) یا انگلیسی' : 'English (LTR) or Persian (RTL)'}</div></div>
      <select id="set-lang"><option value="en"${set.lang === 'en' ? ' selected' : ''}>English</option>
      <option value="fa"${set.lang === 'fa' ? ' selected' : ''}>فارسی</option></select></div>`
    + toggle('jalali', fa ? 'تاریخ شمسی' : 'Jalali (Persian) calendar', fa ? 'نمایش تاریخ پیام‌ها و تماس‌ها به صورت شمسی' : 'Display message and call dates in Persian solar calendar'),
  );

  html += group(
    fa ? 'هوشمندسازی و OTP' : 'Verification codes & privacy',
    toggle('copy_codes', fa ? 'کپی خودکار کدهای تأیید' : 'Copy verification codes', fa ? 'رمز پویا و کدهای ورود به محض رسیدن آماده Paste هستند.' : 'Bank and login OTPs are ready to paste the moment they arrive.')
    + toggle('otp_from_apps', fa ? 'تشخیص کد از اعلان اپ‌ها' : 'Detect codes in app notifications', fa ? 'تشخیص خودکار کد از تلگرام، جیمیل، بله و سایر اپ‌ها.' : 'Extract verification codes from Telegram, Gmail, and other app alerts.')
    + `<div class="set-row"><div><div class="label">${fa ? 'پاک‌سازی امن کلیپ‌بورد پس از کپی کد' : 'Auto-clear copied code'}</div>
        <div class="hint">${fa ? 'برای امنیت، اگر کلیپ‌بورد هنوز همان کد باشد بعد از این زمان پاک می‌شود.' : 'Clears the clipboard only if it still holds the copied code.'}</div></div>
        <select id="set-clear-code">
          <option value="0"${!set.clear_code_after ? ' selected' : ''}>${fa ? 'خاموش' : 'Off'}</option>
          <option value="60"${set.clear_code_after === 60 ? ' selected' : ''}>60s</option>
          <option value="120"${set.clear_code_after === 120 ? ' selected' : ''}>2 min</option>
          <option value="300"${set.clear_code_after === 300 ? ' selected' : ''}>5 min</option>
        </select></div>`
    + toggle('privacy_on_lock', fa ? 'حالت حریم خصوصی هوشمند' : 'Smart privacy mode', fa ? 'مخفی کردن اعلان‌ها هنگام قفل بودن ویندوز، بازی تمام‌صفحه یا ارائه.' : 'Hide toast banners when Windows is locked, fullscreen, or presenting.'),
  );

  html += group(
    fa ? 'این کامپیوتر' : 'This computer',
    toggle('autostart', fa ? 'اجرا با روشن شدن ویندوز' : 'Start with Windows', fa ? 'پُل بی‌صدا کنار ساعت می‌ماند تا همیشه وصل باشید.' : 'Pol sits quietly in the tray so messages always arrive.')
    + toggle('toast_sms', fa ? 'اعلان پیامک جدید' : 'Notify on new SMS', fa ? 'همراه با پاسخ سریع مستقیم داخل اعلان ویندوز.' : 'With an inline reply box right in the Windows banner.')
    + toggle('toast_apps', fa ? 'اعلان اپ‌های گوشی' : 'Notify for phone apps', fa ? 'همراه با عکس، دکمه‌های اکشن و قابلیت بی‌صدا کردن هر اپ.' : 'Includes images, action buttons, and per-app mute.')
    + toggle('toast_calls', fa ? 'اعلان تماس ورودی' : 'Notify on incoming calls', fa ? 'نمایش تماس‌گیرنده همراه با رد تماس و پیامک سریع.' : 'Shows caller with Decline and Decline + SMS buttons.')
    + toggle('mute_ad_toasts', fa ? 'مسدود کردن نوتیف‌های تبلیغاتی روی دسکتاپ' : 'Mute promotional / ad desktop toasts', fa ? 'پیامک‌ها و اعلان‌های تبلیغاتی (تخفیف، جشنواره، لغو۱۱) روی دسکتاپ پاپ‌آپ نشوند؛ کد تأیید و بانک همیشه نشان داده می‌شوند.' : 'Suppress ad SMS & promo push banners on Windows while always allowing OTPs, bank alerts, and chats.')
    + toggle('pause_media_on_call', fa ? 'توقف خودکار مدیای ویندوز هنگام تماس' : 'Auto-pause PC media on incoming call', fa ? 'وقتی گوشی زنگ می‌خورد، موزیک یا ویدیوی ویندوز خودکار Pause می‌شود.' : 'Automatically pauses playing Windows media when your phone rings.')
    + toggle('auto_clipboard', fa ? 'همگام‌سازی خودکار کلیپ‌بورد PC به گوشی' : 'Auto-sync PC clipboard to phone', fa ? 'هر متنی در ویندوز کپی کنید خودکار به گوشی فرستاده می‌شود (خاموش = ارسال دستی با Ctrl+Alt+V).' : 'Automatically pushes copied PC text to the phone (off = manual via Ctrl+Alt+V).')
    + toggle('auto_sync_photos', fa ? 'همگام‌سازی خودکار عکس‌ها و اسکرین‌شات‌ها' : 'Auto-sync new photos & screenshots', fa ? 'عکس‌ها و اسکرین‌شات‌های جدید گوشی بی‌صدا در Pictures/Pol Sync ذخیره می‌شوند.' : 'Silently streams new phone photos & screenshots to Pictures/Pol Sync.')
    + toggle('low_battery_alert', fa ? 'هشدار کم بودن باتری گوشی' : 'Low battery alert (≤ 15%)', fa ? 'وقتی شارژ گوشی زیر ۱۵٪ رسید روی ویندوز یادآوری می‌کند.' : 'Reminds you on Windows when phone battery drops to 15%.')
    + toggle('usb_fallback', fa ? 'اتصال خودکار از طریق کابل USB (ADB)' : 'USB cable fallback (ADB)', fa ? 'اگر وای‌فای مسدود باشد (دانشگاه/کافه)، با کابل USB خودکار وصل می‌شود.' : 'Automatically bridges over USB when Wi-Fi blocks local traffic.')
    + toggle('hotkeys', fa ? 'شورتکات‌های سراسری ویندوز' : 'Global hotkeys', 'Ctrl+Alt+P (toggle Pol) · Ctrl+Alt+V (send clipboard)')
    + `<div class="set-row"><div><div class="label">${fa ? 'تست اعلان ویندوز' : 'Test notification'}</div>
      <div class="hint">${fa ? 'بررسی اینکه ویندوز اجازه نمایش اعلان‌های پُل را می‌دهد.' : 'Verify Windows lets Pol notifications appear.'}</div></div>
      <button class="lg-btn sm" id="test-toast">${fa ? 'ارسال تست' : 'Send a test'}</button></div>`,
  );

  const devices = st.devices || [];
  let phoneBody = `<div class="set-row"><div><div class="label" dir="auto">${esc(st.name || 'Phone')}</div>
      <div class="hint">${st.connected
        ? `Android ${esc(info.release || '')} · ${esc(info.model || '')} · ${esc((st.transport || 'wifi').toUpperCase())} ${esc(st.peer_ip || '')} · E2E v2`
        : (fa ? 'متصل نیست' : 'Not connected')}</div></div>
      <div class="set-inline">
        <button class="lg-btn sm" id="reconnect">${fa ? 'اتصال مجدد' : 'Reconnect'}</button>
        <button class="lg-btn sm ${st.ringing ? 'lg-lit lg-red' : ''}" id="ring" ${st.connected ? '' : 'disabled'}>${esc(st.ringing ? tr('ringing_on') : tr('ringing_off'))}</button>
      </div></div>
    <div class="set-row"><div><div class="label">${fa ? 'آدرس دستی / VPN گوشی (اختیاری)' : 'Manual / VPN phone IP (optional)'}</div>
      <div class="hint">${fa ? 'برای اتصال از راه دور با Tailscale یا WireGuard بدون کلود.' : 'Connect over Tailscale/WireGuard away from home Wi-Fi.'}</div></div>
      <div class="set-inline">
        <input id="manual-host" class="set-input" placeholder="100.64.x.x" value="${esc(st.manual_host || '')}">
        <button class="lg-btn sm lg-lit lg-blue" id="save-host">${fa ? 'ذخیره' : 'Save'}</button>
      </div></div>`;

  if (devices.length > 1) {
    for (const d of devices) {
      phoneBody += `<div class="set-row"><div><div class="label" dir="auto">${esc(d.name || d.id)}</div>
        <div class="hint">${esc(d.last_ip || '')}${d.active ? (fa ? ' · فعال' : ' · Active') : ''}</div></div>
        <div class="set-inline">
          ${d.active ? '' : `<button class="lg-btn sm" data-switch-dev="${esc(d.id)}">${fa ? 'انتخاب' : 'Switch'}</button>`}
          <button class="lg-btn sm lg-lit lg-red" data-unpair-dev="${esc(d.id)}">${fa ? 'حذف' : 'Unpair'}</button>
        </div></div>`;
    }
  }
  phoneBody += `<div class="set-row"><div><div class="label">${fa ? 'افزودن گوشی دیگر' : 'Pair another phone'}</div>
    <div class="hint">${fa ? 'نمایش کد QR برای اضافه کردن دستگاه دوم.' : 'Show a QR code to add a second phone or tablet.'}</div></div>
    <button class="lg-btn sm" id="add-device">${fa ? 'افزودن دستگاه' : 'Add phone'}</button></div>`;

  if (st.connected) {
    phoneBody += perm(perms.sms, fa ? 'پیامک‌ها' : 'SMS')
      + perm(perms.contacts, fa ? 'نام مخاطبین' : 'Contact names')
      + perm(perms.notif, fa ? 'اعلان‌ها و مدیا' : 'App notifications & media')
      + perm(perms.calls, fa ? 'تماس‌ها' : 'Calls')
      + perm(perms.photos, fa ? 'عکس‌های اخیر' : 'Recent photos')
      + perm(perms.control, fa ? 'کنترل لمسی و کیبورد از راه دور' : 'Remote touch & keyboard control');
  }

  phoneBody += `<div class="set-row"><div><div class="label">${fa ? 'گزارش عیب‌یابی' : 'Diagnostics'}</div>
      <div class="hint">Pol v${esc(st.version || '3.0.0')} · ${fa ? 'بدون پیامک و کلیدهای امنیتی.' : 'Exports logs & state without messages or keys.'}</div></div>
      <button class="lg-btn sm" id="export-diag">${fa ? 'ذخیره گزارش' : 'Export diagnostics'}</button></div>
    <div class="set-row"><div><div class="label">${fa ? 'لغو اتصال گوشی فعلی' : 'Unpair current phone'}</div>
      <div class="hint">${fa ? 'برای اتصال مجدد باید کد QR را دوباره اسکن کنید.' : 'Forgets this phone until you scan a QR code again.'}</div></div>
      <button class="lg-btn sm lg-lit lg-red" id="unpair">${fa ? 'لغو اتصال' : 'Unpair'}</button></div>`;

  html += group(fa ? 'گوشی و شبکه' : 'Phone & network', phoneBody);
  $('#settings').innerHTML = html;
}

/* ------------------------------------------------------------------ events */

window.polEvent = ({ event, data }) => {
  switch (event) {
    case 'state': {
      const was = S.st && S.st.connected;
      const wasPaired = S.st && S.st.paired;
      S.st = data;
      if (!data.paired) { S.threads = []; S.notifs = []; S.cur = null; S.drawn = null; S.calls = []; S.photos = []; S.bank = null; }
      if (data.paired && (!wasPaired || S.addingDevice)) {
        if (S.addingDevice && data.connected) S.addingDevice = false;
        if (!wasPaired) S.view = 'sms';
      }
      if (!data.connected) { $('#call').hidden = true; S.incomingCall = null; S.bank = null; }
      renderChrome();
      if (S.view === 'settings') renderSettings();
      if (S.view === 'bank' && !data.connected) renderBank();
      if (data.connected && !was) {
        loadThreads();
        loadNotifs();
        loadTransfers();
        if (S.cur && !S.cur.isNew) loadMessages();
        if (S.view === 'bank') loadBank();
        if (S.view === 'calls') loadCalls();
        if (S.view === 'photos') loadPhotos();
      }
      break;
    }
    case 'paired':
      S.addingDevice = false;
      S.view = 'sms';
      renderChrome();
      break;
    case 'otps':
      if (S.st) S.st.otps = data.items || [];
      renderChrome();
      break;
    case 'media':
      if (S.st) S.st.media = data;
      renderChrome();
      break;
    case 'ring_state':
      if (S.st) S.st.ringing = !!data.on;
      if (S.view === 'settings') renderSettings();
      break;
    case 'sms_new': {
      const key = addrKey(data.address);
      let t = S.threads.find((x) => addrKey(x.address) === key);
      const isOpen = S.cur && addrKey(S.cur.address) === key && S.view === 'sms';
      if (t) {
        Object.assign(t, { body: data.body, date: data.date, type: 1, cat: data.cat || t.cat || 'personal' });
        if (isOpen) { t.unread = 0; api.mark_read(t.tid, data.date); }
        else t.unread = (t.unread || 0) + 1;
      } else {
        t = {
          tid: -Date.now(), address: data.address, name: data.name || '',
          body: data.body, date: data.date, type: 1, unread: isOpen ? 0 : 1, sub: data.sub ?? -1,
          cat: data.cat || 'personal',
        };
        S.threads.unshift(t);
      }
      S.threads.sort((a, b) => b.date - a.date);
      if (isOpen && S.cur) {
        const dup = S.cur.items.some((m) => m.body === data.body && Math.abs(m.date - data.date) < 5000);
        if (!dup) {
          S.cur.items.push({ id: -Date.now(), body: data.body, date: data.date, type: 1, sub: data.sub ?? -1, code: data.code });
          renderMessagesOnly(true);
        }
      }
      renderChrome();
      if (S.view === 'sms') renderThreads();
      if (S.view === 'bank' && (data.cat === 'bank' || t.cat === 'bank')) loadBank();
      break;
    }
    case 'sms_changed':
      loadThreads();
      if (S.cur && !S.cur.isNew) loadMessages();
      break;
    case 'notifs': loadNotifs(); break;
    case 'notif':
      S.notifs = [data, ...S.notifs.filter((n) => n.key !== data.key)];
      wantIcon(data.pkg);
      renderChrome();
      if (S.view === 'notifs') renderNotifs();
      break;
    case 'notif_gone':
      S.notifs = S.notifs.filter((n) => n.key !== data.key);
      if (S.replying === data.key) S.replying = null;
      renderChrome();
      if (S.view === 'notifs') renderNotifs();
      break;
    case 'icon': wantIcon(data.pkg, true); break;
    case 'call':
      S.incomingCall = data.state === 'ringing' ? data : null;
      $('#call').hidden = data.state !== 'ringing';
      $('#call-who').textContent = data.name || data.number || 'Unknown number';
      $('#call-quick-sms').hidden = !data.number;
      if (data.state === 'idle' && S.view === 'calls') loadCalls();
      break;
    case 'clip_received':
      flash(lang() === 'fa' ? 'کلیپ‌بورد از گوشی دریافت شد' : 'Clipboard updated from phone');
      break;
    case 'clip_sent':
      flash(tr('clip_sent'));
      break;
    case 'transfer': {
      const idx = S.transfers.findIndex((x) => x.id === data.id);
      if (idx >= 0) S.transfers[idx] = data; else S.transfers.unshift(data);
      renderChrome();
      if (S.view === 'files') renderTransfers();
      break;
    }
    case 'screen_frame': {
      const img = $('#mirror-img');
      const canvas = $('#mirror-canvas');
      const emp = $('#mirror-empty');
      if (img && data.jpg) {
        img.src = `data:image/jpeg;base64,${data.jpg}`;
        if (canvas) canvas.hidden = false;
        if (emp) emp.hidden = true;
      }
      if (S.st && !S.st.mirroring) {
        S.st.mirroring = true;
        renderChrome();
      }
      break;
    }
    case 'screen_state':
      if (S.st) S.st.mirroring = !!data.active;
      renderChrome();
      break;
    case 'camera_captured':
      S.lastCam = data;
      renderCamBanner();
      flash(data.copied ? tr('cam_copied') : tr('cam_saved'));
      if (S.view === 'photos') loadPhotos(false);
      break;
    case 'camera_canceled':
      flash(tr('cam_canceled'));
      break;
    case 'photo_synced':
      flash(tr('photo_synced_msg', { name: data.name || '' }));
      break;
    case 'scratchpad': {
      const txt = data.text || '';
      if (S.st?.settings) S.st.settings.scratchpad = txt;
      const sp = $('#scratchpad');
      if (sp && document.activeElement !== sp) sp.value = txt;
      break;
    }
    case 'open_sms': loadThreads().then(() => openByAddress(data.address)); break;
    case 'open_notifs': go('notifs'); break;
    case 'open_files': go('files'); break;
    case 'send_failed': flash(tr('reply_failed')); openByAddress(data.address); break;
    default: break;
  }
};

/* ----------------------------------------------------------- interactions */

document.addEventListener('click', async (e) => {
  const t = e.target.closest('button, [data-go]');
  if (!t) {
    if (!e.target.closest('.thread-head')) { const pop = $('#contact-pop'); if (pop) pop.hidden = true; }
    return;
  }
  if (t.dataset.go) return go(t.dataset.go);
  if (t.dataset.cat) { S.smsCat = t.dataset.cat; renderThreads(); return; }
  if (t.dataset.copyText) { await api.copy(t.dataset.copyText); flash(tr('copied_text')); return; }
  if (t.dataset.nav) {
    if (!S.st?.connected) return;
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    api.ctrl_nav(t.dataset.nav);
    return;
  }
  if (t.dataset.ctrlKey) {
    if (!S.st?.connected) return;
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    api.ctrl_key(t.dataset.ctrlKey);
    return;
  }
  if (t.dataset.ringer) {
    const res = await api.set_ringer(t.dataset.ringer);
    if (res && res.err === 'dnd') flash(tr('ringer_dnd'));
    else if (res && res.ok) {
      if (S.st?.info) S.st.info.ringer = t.dataset.ringer;
      renderChrome();
    } else flash(tr('offline_ph'));
    return;
  }
  if (t.dataset.tid !== undefined) {
    const row = S.threads.find((x) => String(x.tid) === t.dataset.tid)
      || (S.searchHits || []).find((x) => String(x.tid) === t.dataset.tid);
    if (row) openThread(row);
    return;
  }
  if (t.dataset.code) return copyCode(t.dataset.code);
  if (t.dataset.retry !== undefined) return sendCurrent(S.cur.pending[Number(t.dataset.retry)]);
  if (t.dataset.sim !== undefined) { S.cur.sub = Number(t.dataset.sim); return syncComposer(); }
  if (t.dataset.pickNum !== undefined) {
    const inp = $('#new-address');
    if (inp) inp.value = t.dataset.pickNum;
    if (S.cur) { S.cur.address = t.dataset.pickNum; S.cur.name = t.dataset.pickName || ''; }
    const pop = $('#contact-pop'); if (pop) pop.hidden = true;
    $('#compose-text')?.focus();
    return;
  }
  if (t.dataset.dial) {
    const res = await api.dial(t.dataset.dial);
    flash(res && res.ok ? tr('dial_sent') : tr('offline_ph'));
    return;
  }
  if (t.dataset.msgAddr) { openByAddress(t.dataset.msgAddr, t.dataset.msgName || ''); return; }
  if (t.dataset.media) { api.media_cmd(t.dataset.media); return; }
  if (t.dataset.photoCopy) {
    flash('…');
    const res = await api.fetch_photo(Number(t.dataset.photoCopy), 'copy');
    flash(res && res.ok ? tr('copied_img') : tr('offline_ph'));
    return;
  }
  if (t.dataset.photoSave) {
    flash('…');
    const res = await api.fetch_photo(Number(t.dataset.photoSave), 'save');
    flash(res && res.ok ? tr('saved_img') : tr('offline_ph'));
    return;
  }
  if (t.dataset.openFile) { api.open_file(t.dataset.openFile); return; }
  if (t.dataset.revealFile) { api.reveal_file(t.dataset.revealFile); return; }
  if (t.dataset.switchDev) {
    S.st = await api.switch_device(t.dataset.switchDev);
    S.threads = []; S.notifs = []; S.cur = null; S.drawn = null;
    renderChrome(); renderSettings();
    return;
  }
  if (t.dataset.unpairDev) {
    await api.unpair(t.dataset.unpairDev);
    S.st = await api.state();
    renderChrome(); if (S.view === 'settings') renderSettings();
    return;
  }
  if (t.dataset.nact !== undefined) {
    const row = t.closest('.notif');
    const res = await api.notif_action(row.dataset.key, Number(t.dataset.nact));
    if (res && res.ok) flash('✓');
    return;
  }
  if (t.dataset.set) {
    S.st = Object.assign(S.st, await api.set_setting(t.dataset.set, t.getAttribute('aria-checked') !== 'true'));
    renderChrome();
    if (S.view === 'settings') renderSettings();
    if (S.view === 'sms') { renderThreads(); renderMessagesOnly(false); }
    return;
  }
  if (t.dataset.act) {
    const row = t.closest('.notif'); const key = row.dataset.key; const pkg = row.dataset.pkg;
    if (t.dataset.act === 'dismiss') {
      S.notifs = S.notifs.filter((n) => n.key !== key);
      renderChrome(); renderNotifs();
      api.dismiss(key);
    } else if (t.dataset.act === 'mute') {
      const muted = (S.st.settings.muted_apps || []).includes(pkg);
      S.st = Object.assign(S.st, await api.set_setting('mute_app', { pkg, muted: !muted }));
      renderNotifs();
    } else if (t.dataset.act === 'reply') {
      S.replying = S.replying === key ? null : key;
      document.activeElement?.blur();
      renderNotifs();
    }
    return;
  }

  if (t.classList.contains('theme-toggle')) {
    const next = effectiveDark() ? 'light' : 'dark';
    S.st = Object.assign(S.st, await api.set_setting('theme', next));
    applyTheme();
    if (S.view === 'settings') renderSettings();
    return;
  }

  switch (t.id) {
    case 'new-sms': newThread(); break;
    case 'more-threads': loadThreads(true); break;
    case 'older': loadMessages(true); break;
    case 'compose-send': sendCurrent(); break;
    case 'clear-notifs': S.notifs = []; renderChrome(); renderNotifs(); api.dismiss_all(); break;
    case 'toggle-snooze':
      S.st = await api.snooze(S.st.snoozed ? 0 : 60);
      renderChrome();
      break;
    case 'snooze-off':
      S.st = await api.snooze(0);
      renderChrome();
      break;
    case 'call-reject': $('#call').hidden = true; S.incomingCall = null; api.reject_call(); break;
    case 'call-quick-sms': {
      const num = S.incomingCall?.number;
      $('#call').hidden = true;
      S.incomingCall = null;
      if (num) {
        const res = await api.reject_call_sms(num, tr('quick_sms_default'));
        flash(res && res.ok ? tr('reply_sent') : tr('reply_failed'));
      } else api.reject_call();
      break;
    }
    case 'dial-btn': {
      const num = ($('#dial-input')?.value || '').trim();
      if (num) { const r = await api.dial(num); flash(r && r.ok ? tr('dial_sent') : tr('offline_ph')); }
      break;
    }
    case 'refresh-calls': loadCalls(); break;
    case 'refresh-bank': loadBank(); break;
    case 'refresh-photos': S.thumbs = {}; loadPhotos(false); break;
    case 'more-photos': loadPhotos(true); break;
    case 'cam-capture':
    case 'cam-capture-2': {
      const res = await api.capture_photo('clipboard');
      flash(res && res.ok ? tr('cam_opened') : tr('offline_ph'));
      break;
    }
    case 'cam-banner-close':
      S.lastCam = null;
      renderCamBanner();
      break;
    case 'open-sync-dir':
      api.open_photo_sync();
      break;
    case 'toggle-auto-sync': {
      const cur = !!S.st?.settings?.auto_sync_photos;
      S.st = Object.assign(S.st, await api.set_setting('auto_sync_photos', !cur));
      renderChrome();
      if (S.view === 'settings') renderSettings();
      break;
    }
    case 'mirror-toggle': {
      if (S.st?.mirroring) {
        await api.mirror_stop();
        S.st.mirroring = false;
        renderChrome();
      } else {
        const res = await api.mirror_start();
        flash(res && res.ok ? tr('mirror_prompt') : tr('offline_ph'));
      }
      break;
    }
    case 'scrcpy-btn': {
      const res = await api.launch_scrcpy();
      if (!res || !res.ok) flash('scrcpy not found');
      break;
    }
    case 'open-a11y': {
      const res = await api.open_accessibility();
      flash(res && res.ok ? tr('a11y_opened') : tr('offline_ph'));
      break;
    }
    case 'mirror-kbd-send': {
      sendMirrorKbdInput();
      break;
    }
    case 'scratch-copy': {
      const val = $('#scratchpad')?.value || '';
      if (val) { await api.copy(val); flash(tr('copied_text')); }
      break;
    }
    case 'pick-files': await api.pick_files(); break;
    case 'open-downloads': api.open_downloads(); break;
    case 'quick-clip':
    case 'clip-send-pc': {
      const r = await api.send_clipboard();
      flash(r && r.ok ? (r.kind === 'image' ? tr('img_sent') : tr('clip_sent'))
        : (r && r.err === 'empty' ? tr('clip_empty') : tr('offline_ph')));
      break;
    }
    case 'clip-send-img': {
      const r = await api.send_clipboard_image();
      flash(r && r.ok ? tr('img_sent') : (r && r.err === 'empty' ? tr('img_empty') : tr('offline_ph')));
      break;
    }
    case 'clip-send-input': {
      const inp = $('#clip-input');
      const val = (inp?.value || '').trim();
      if (!val) return;
      const r = await api.send_clipboard(val);
      if (r && r.ok) { inp.value = ''; flash(tr('clip_sent')); } else flash(tr('offline_ph'));
      break;
    }
    case 'clip-open-url': {
      const inp = $('#clip-input');
      let val = (inp?.value || '').trim();
      if (!val) return;
      if (!/^https?:\/\//i.test(val)) val = 'https://' + val;
      const ok = await api.open_url_phone(val);
      if (ok) { inp.value = ''; flash(tr('url_opened')); } else flash(tr('offline_ph'));
      break;
    }
    case 'pair-retry': renderPair(); break;
    case 'pair-cancel':
      S.addingDevice = false;
      await api.pair_cancel();
      S.st = await api.state();
      renderChrome();
      break;
    case 'add-device':
      S.addingDevice = true;
      S.st.pairing = false;
      renderChrome();
      break;
    case 'reconnect':
      await api.reconnect();
      flash(tr('searching'));
      break;
    case 'save-host': {
      const host = ($('#manual-host')?.value || '').trim();
      S.st = await api.set_manual_host(host);
      flash('✓');
      break;
    }
    case 'ring': {
      const next = !S.st.ringing;
      await api.ring(next);
      S.st.ringing = next;
      renderSettings();
      break;
    }
    case 'export-diag': {
      const res = await api.export_diagnostics();
      if (res && res.ok) flash('pol-diagnostics.txt');
      break;
    }
    case 'test-toast': {
      const res = await api.test_toast();
      if (!res || !res.ok) flash('Windows refused the notification');
      else if (res.blocked === 'policy') flash('Notifications are turned off by policy');
      else if (res.blocked) flash('Notifications are off in Windows Settings');
      else flash('Sent. If nothing appeared, check Do not disturb in Windows');
      break;
    }
    case 'unpair':
      if (t.dataset.sure) { await api.unpair(); } else {
        t.dataset.sure = '1'; t.textContent = lang() === 'fa' ? 'بله، حذف شود' : 'Yes, unpair';
        setTimeout(() => { if (t.isConnected) { delete t.dataset.sure; t.textContent = lang() === 'fa' ? 'لغو اتصال' : 'Unpair'; } }, 4000);
      }
      break;
    default: break;
  }
});

document.addEventListener('change', async (e) => {
  if (e.target.id === 'set-theme') {
    S.st = Object.assign(S.st, await api.set_setting('theme', e.target.value));
    applyTheme();
  }
  if (e.target.id === 'set-lang') {
    S.st = Object.assign(S.st, await api.set_setting('lang', e.target.value));
    if (e.target.value === 'fa' && !S.st.settings.jalali) {
      S.st = Object.assign(S.st, await api.set_setting('jalali', true));
    }
    S.drawn = null;
    renderChrome();
    renderSettings();
  }
  if (e.target.id === 'set-clear-code') {
    S.st = Object.assign(S.st, await api.set_setting('clear_code_after', Number(e.target.value)));
  }
  if (e.target.id === 'vol-media') {
    const val = Number(e.target.value);
    if (S.st?.info) S.st.info.vol_media = val;
    api.set_volume('media', val);
  }
  if (e.target.id === 'vol-ring') {
    const val = Number(e.target.value);
    if (S.st?.info) S.st.info.vol_ring = val;
    api.set_volume('ring', val);
  }
});

/* Pointer-tracking liquid optical refraction on capsules & glass buttons */
document.addEventListener('pointermove', (e) => {
  const el = e.target.closest('.lg-pill, .lg-btn');
  if (!el) return;
  const r = el.getBoundingClientRect();
  el.style.setProperty('--mx', `${e.clientX - r.left}px`);
  el.style.setProperty('--my', `${e.clientY - r.top}px`);
}, { passive: true });

if (window.matchMedia) {
  window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => {
    if ((S.st?.settings?.theme || 'auto') === 'auto') applyTheme();
  });
}

document.addEventListener('submit', async (e) => {
  const form = e.target.closest('.notif .reply');
  if (!form) return;
  e.preventDefault();
  const key = form.closest('.notif').dataset.key;
  const text = form.querySelector('input').value.trim();
  if (!text) return;
  S.replying = null;
  document.activeElement?.blur();
  renderNotifs();
  const res = await api.reply(key, text);
  flash(res && res.ok ? tr('reply_sent') : tr('reply_failed'));
});

let scratchTimer = null;
document.addEventListener('input', (e) => {
  if (e.target.id === 'search') onSearchInput(e.target.value);
  if (e.target.id === 'compose-text') syncComposer();
  if (e.target.id === 'new-address') queryContacts(e.target.value);
  if (e.target.id === 'vol-media') {
    const maxM = Math.max(1, Number(e.target.max || 15));
    $('#vol-media-val').textContent = `${Math.round((Number(e.target.value) / maxM) * 100)}%`;
  }
  if (e.target.id === 'vol-ring') {
    const maxR = Math.max(1, Number(e.target.max || 7));
    $('#vol-ring-val').textContent = `${Math.round((Number(e.target.value) / maxR) * 100)}%`;
  }
  if (e.target.id === 'scratchpad') {
    const val = e.target.value;
    if (S.st?.settings) S.st.settings.scratchpad = val;
    clearTimeout(scratchTimer);
    scratchTimer = setTimeout(() => api.set_scratchpad(val), 450);
  }
});

document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault();
    if (S.view !== 'sms') go('sms');
    $('#search')?.focus();
    $('#search')?.select();
    return;
  }
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'n') {
    e.preventDefault();
    if (S.st?.paired) newThread();
    return;
  }
  if (e.target.id === 'compose-text' && e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault();
    sendCurrent();
  }
  if (e.target.id === 'new-address' && e.key === 'Enter') {
    e.preventDefault();
    const pop = $('#contact-pop'); if (pop) pop.hidden = true;
    $('#compose-text')?.focus();
  }
  if (e.key === 'Escape') {
    if (e.target.id === 'mirror-stage' && S.st?.connected && S.st?.info?.perms?.control !== false) {
      e.preventDefault();
      api.ctrl_nav('back');
      return;
    }
    if (S.replying) { S.replying = null; document.activeElement?.blur(); renderNotifs(); }
    const pop = $('#contact-pop'); if (pop) pop.hidden = true;
  }
  if (e.target.id === 'mirror-kbd-input' && !e.isComposing) {
    if (e.key === 'Enter') {
      e.preventDefault();
      sendMirrorKbdInput();
    } else if (e.key === 'Backspace' && !e.target.value) {
      e.preventDefault();
      if (S.st?.connected && S.st?.info?.perms?.control !== false) api.ctrl_key('backspace');
    }
    return;
  }
  if (e.target.id === 'mirror-stage' && S.st?.connected && !e.ctrlKey && !e.metaKey && !e.altKey) {
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    if (e.key === 'Backspace') { e.preventDefault(); api.ctrl_key('backspace'); }
    else if (e.key === 'Enter') { e.preventDefault(); api.ctrl_key('enter'); }
    else if (e.key.length === 1) { e.preventDefault(); api.ctrl_text(e.key); }
  }
});

/* ------------------------------------------- interactive mirror control */

function sendMirrorKbdInput() {
  const inp = $('#mirror-kbd-input');
  if (!inp || !S.st?.connected) return;
  if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
  const val = inp.value;
  if (val) {
    api.ctrl_text(val);
    inp.value = '';
  } else {
    api.ctrl_key('enter');
  }
  inp.focus();
}

function mirrorNormCoords(e) {
  const img = $('#mirror-img');
  const canvas = $('#mirror-canvas');
  if (!img || !canvas || canvas.hidden) return null;
  const r = img.getBoundingClientRect();
  if (r.width <= 1 || r.height <= 1) return null;
  let left = r.left; let top = r.top; let w = r.width; let h = r.height;
  if (img.naturalWidth > 0 && img.naturalHeight > 0) {
    const natRatio = img.naturalWidth / img.naturalHeight;
    const boxRatio = r.width / r.height;
    if (Math.abs(natRatio - boxRatio) > 0.01) {
      if (boxRatio > natRatio) {
        w = r.height * natRatio;
        left = r.left + (r.width - w) / 2;
      } else {
        h = r.width / natRatio;
        top = r.top + (r.height - h) / 2;
      }
    }
  }
  const x = Math.max(0.002, Math.min(0.998, (e.clientX - left) / w));
  const y = Math.max(0.002, Math.min(0.998, (e.clientY - top) / h));
  return { x, y, px: e.clientX - r.left, py: e.clientY - r.top };
}

function spawnTouchRipple(px, py) {
  const layer = $('#touch-layer');
  if (!layer) return;
  const dot = document.createElement('span');
  dot.className = 'touch-ripple';
  dot.style.left = `${px}px`;
  dot.style.top = `${py}px`;
  layer.appendChild(dot);
  setTimeout(() => dot.remove(), 450);
}

(() => {
  const img = $('#mirror-img');
  const stage = $('#mirror-stage');
  if (!img || !stage) return;
  let down = null;
  let lastWheel = 0;

  img.addEventListener('pointerdown', (e) => {
    if (!S.st?.connected) return;
    if (e.button === 1) {
      e.preventDefault();
      if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
      api.ctrl_nav('home');
      return;
    }
    if (e.button !== 0) return;
    const p = mirrorNormCoords(e);
    if (!p) return;
    e.preventDefault();
    stage.focus();
    try { img.setPointerCapture(e.pointerId); } catch (_) {}
    down = { x: p.x, y: p.y, t: performance.now(), id: e.pointerId };
    spawnTouchRipple(p.px, p.py);
  });

  const finishPointer = (e) => {
    if (!down || e.pointerId !== down.id) return;
    const start = down;
    down = null;
    try { img.releasePointerCapture(e.pointerId); } catch (_) {}
    if (!S.st?.connected) return;
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    const p = mirrorNormCoords(e) || start;
    const dist = Math.hypot(p.x - start.x, p.y - start.y);
    const dt = Math.round(performance.now() - start.t);
    if (dist < 0.016) {
      api.ctrl_tap(start.x, start.y, dt >= 420 ? Math.min(dt, 1800) : 45);
    } else {
      spawnTouchRipple(p.px, p.py);
      api.ctrl_swipe(start.x, start.y, p.x, p.y, Math.max(80, Math.min(1200, dt)));
    }
  };

  img.addEventListener('pointerup', finishPointer);
  img.addEventListener('pointercancel', () => { down = null; });

  img.addEventListener('contextmenu', (e) => {
    e.preventDefault();
    if (!S.st?.connected) return;
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    api.ctrl_nav('back');
  });

  img.addEventListener('wheel', (e) => {
    if (!S.st?.connected) return;
    e.preventDefault();
    const now = performance.now();
    if (now - lastWheel < 140) return;
    lastWheel = now;
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    const p = mirrorNormCoords(e) || { x: 0.5, y: 0.5 };
    const downDir = e.deltaY > 0;
    const y1 = downDir ? Math.min(0.84, Math.max(0.45, p.y + 0.14)) : Math.max(0.16, Math.min(0.55, p.y - 0.14));
    const y2 = downDir ? Math.max(0.16, y1 - 0.28) : Math.min(0.84, y1 + 0.28);
    api.ctrl_swipe(p.x, y1, p.x, y2, 180);
  }, { passive: false });

  stage.addEventListener('paste', (e) => {
    if (document.activeElement !== stage || !S.st?.connected) return;
    if (S.st?.info?.perms?.control === false) { flash(tr('ctrl_perm_toast')); return; }
    const txt = e.clipboardData?.getData('text');
    if (txt) { e.preventDefault(); api.ctrl_text(txt); }
  });
})();

/* ----------------------------------------------------- global drag & drop */

let dragDepth = 0;
window.addEventListener('dragenter', (e) => {
  if (!S.st?.connected || !e.dataTransfer?.types?.includes('Files')) return;
  e.preventDefault();
  dragDepth++;
  $('#drop-sub').textContent = S.st.name || '';
  $('#drop-overlay').hidden = false;
});
window.addEventListener('dragover', (e) => {
  if (!S.st?.connected || !e.dataTransfer?.types?.includes('Files')) return;
  e.preventDefault();
});
window.addEventListener('dragleave', () => {
  if (dragDepth > 0) dragDepth--;
  if (dragDepth === 0) $('#drop-overlay').hidden = true;
});
window.addEventListener('drop', async (e) => {
  e.preventDefault();
  dragDepth = 0;
  $('#drop-overlay').hidden = true;
  if (!S.st?.connected) return;
  const files = Array.from(e.dataTransfer?.files || []);
  if (!files.length) return;
  go('files');
  for (const f of files) {
    if (f.size > 50 * 1024 * 1024) {
      flash(`${f.name}: use "Send files" button for files > 50 MB`);
      continue;
    }
    const buf = await f.arrayBuffer();
    const bytes = new Uint8Array(buf);
    let bin = '';
    for (let i = 0; i < bytes.length; i += 0x8000) {
      bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
    }
    await api.send_file_b64(f.name, btoa(bin), f.type || '');
  }
});

setInterval(() => { if (S.st && S.st.paired && S.view === 'sms' && !document.hidden) renderThreads(); }, 60000);

async function boot() {
  api = window.pywebview.api;
  S.st = await api.state();
  renderChrome();
  renderThreadShell();
  if (S.st.connected) { loadThreads(); loadNotifs(); loadTransfers(); }
}

if (new URLSearchParams(location.search).has('mock')) {
  const s = document.createElement('script');
  s.src = 'mock.js';
  document.head.appendChild(s);
}
if (window.pywebview && window.pywebview.api) boot();
else window.addEventListener('pywebviewready', boot, { once: true });
