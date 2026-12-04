/* Sample data for inspecting the Pol 2.0 Liquid Glass UI in a browser:
   open index.html?mock (add &theme=light or &theme=dark or &pair). */
(() => {
  const params = new URLSearchParams(location.search);
  const now = Date.now(); const min = 60000; const day = 86400000;
  const paired = !params.has('pair');
  const themePref = params.get('theme') || 'dark';
  const state = {
    paired, connected: paired, pairing: false, name: 'Galaxy A54', active_id: 'dev1',
    manual_host: '', transport: 'wifi', peer_ip: '192.168.1.42', latency_ms: 4, version: '3.0.0',
    ringing: false, mirroring: false, has_scrcpy: false, snoozed: false,
    downloads: 'C:\\Users\\Sina\\Downloads\\Pol', photo_sync_dir: 'C:\\Users\\Sina\\Pictures\\Pol Sync',
    devices: [
      { id: 'dev1', name: 'Galaxy A54', last_ip: '192.168.1.42', manual_host: '', active: true },
    ],
    pc: 'DESKTOP-SINA',
    media: { active: true, playing: true, title: 'Midnight City', artist: 'M83', app: 'Spotify' },
    otps: [{ code: '458912', source: 'Bank Mellat', time: now - 2 * min }],
    info: {
      battery: 82, charging: false, model: 'SM-A546E', release: '15', default_sim: 1, ringer: 'normal',
      vol_media: 9, vol_media_max: 15, vol_ring: 5, vol_ring_max: 7, auto_sync_photos: false,
      sims: [{ id: 1, slot: 0, label: 'MCI' }, { id: 2, slot: 1, label: 'Irancell' }],
      perms: { sms: true, contacts: true, notif: true, calls: true, photos: true, control: true },
    },
    settings: {
      copy_codes: true, clear_code_after: 120, otp_from_apps: true,
      toast_sms: true, toast_apps: true, toast_calls: true, mute_ad_toasts: true, muted_apps: [],
      auto_clipboard: false, pause_media_on_call: true, privacy_on_lock: true,
      low_battery_alert: true, usb_fallback: true, hotkeys: true, auto_sync_photos: false,
      scratchpad: 'شماره کارت بلو:\n6219-8619-1234-5678',
      theme: themePref, lang: params.get('lang') || 'en', jalali: false, autostart: false,
    },
  };
  const threads = [
    { tid: 1, address: 'Bank Mellat', name: '', body: 'خرید\nمبلغ 1,250,000 ریال\nرمز 458912', date: now - 2 * min, type: 1, unread: 1, sub: 1, cat: 'bank' },
    { tid: 2, address: '+989121234567', name: 'مریم احمدی', body: 'باشه، ساعت شش جلوی در می‌بینمت', date: now - 47 * min, type: 1, unread: 0, sub: 1, cat: 'personal' },
    { tid: 3, address: '+989351112233', name: 'آقای کریمی (بنگاه)', body: 'قرارداد را فردا می‌آورم خدمتتان', date: now - 5 * 60 * min, type: 2, unread: 0, sub: 2, cat: 'personal' },
    { tid: 4, address: '+985000210220', name: '', body: 'جشنواره تخفیف ۵۰٪ ویژه امروز! لغو11', date: now - day - 3 * 60 * min, type: 1, unread: 0, sub: 1, cat: 'ads' },
  ];
  const messages = {
    1: [
      { id: 1, body: 'برداشت\nمبلغ 480,000 ریال\nمانده 23,410,000 ریال', date: now - day - 100 * min, type: 1, sub: 1 },
      { id: 2, body: 'خرید\nمبلغ 1,250,000 ریال\nرمز 458912\nزمان 14:32', date: now - 2 * min, type: 1, sub: 1, code: '458912' },
    ],
    2: [
      { id: 1, body: 'سلام، امروز می‌تونی بیای دنبالم؟', date: now - day - 30 * min, type: 1, sub: 1 },
      { id: 2, body: 'سلام. آره، چه ساعتی؟', date: now - day - 28 * min, type: 2, sub: 1 },
      { id: 3, body: 'شش و ربع اونجام', date: now - 50 * min, type: 2, sub: 1 },
      { id: 6, body: 'باشه، ساعت شش جلوی در می‌بینمت', date: now - 47 * min, type: 1, sub: 1 },
    ],
  };
  let notifs = [
    { key: 'a', pkg: 'org.telegram.messenger', app: 'Telegram', title: 'گروه خانواده', text: 'علی: عکس‌های سفر رو فرستادم', time: now - 4 * min, reply: true, actions: [{ i: 0, label: 'Mark as read' }] },
    { key: 'b', pkg: 'com.whatsapp', app: 'WhatsApp', title: 'سارا', text: 'جلسه افتاد به پنجشنبه', time: now - 22 * min, reply: true, actions: [] },
    { key: 'c', pkg: 'ir.divar', app: 'Divar', title: 'پیام تازه دربارهٔ آگهی شما', text: 'سلام، هنوز موجوده؟', time: now - 3 * 60 * min, reply: false, actions: [] },
  ];
  const calls = [
    { number: '+989121234567', name: 'مریم احمدی', type: 'missed', date: now - 15 * min, duration: 0 },
    { number: '+989190001122', name: 'بابا', type: 'in', date: now - 2 * 60 * min, duration: 142 },
    { number: '+989351112233', name: 'آقای کریمی', type: 'out', date: now - day, duration: 58 },
  ];
  const contacts = [
    { name: 'مریم احمدی', number: '+989121234567' },
    { name: 'بابا', number: '+989190001122' },
    { name: 'آقای کریمی', number: '+989351112233' },
  ];
  const transfers = [
    { id: 'in-1', dir: 'in', name: 'IMG_20261130_1102.jpg', size: 2450120, done: 2450120, state: 'done', path: 'C:\\Users\\Sina\\Downloads\\Pol\\IMG_20261130_1102.jpg', time: now - 10 * min },
    { id: 'out-2', dir: 'out', name: 'Pol-Design-Spec.pdf', size: 8420000, done: 5473000, state: 'sending', path: '', time: now - 1 * min },
  ];
  const wait = (v, ms = 60) => new Promise((r) => setTimeout(() => r(JSON.parse(JSON.stringify(v))), ms));
  const qr = Array.from({ length: 33 }, (_, y) => Array.from({ length: 33 }, (_, x) => {
    const eye = (cx, cy) => Math.max(Math.abs(x - cx), Math.abs(y - cy));
    for (const [cx, cy] of [[3, 3], [29, 3], [3, 29]]) { const d = eye(cx, cy); if (d <= 4) return d === 2 || d === 4 ? '0' : '1'; }
    return (x * 7 + y * 13 + ((x * y) % 5)) % 3 === 0 ? '1' : '0';
  }).join(''));
  window.pywebview = { api: {
    state: () => wait(state),
    pair_start: () => wait({ matrix: qr, hosts: ['192.168.1.34'], port: 47821 }),
    pair_cancel: () => wait(true), unpair: () => wait(true),
    switch_device: () => wait(state), set_manual_host: (h) => { state.manual_host = h; return wait(state); },
    reconnect: () => wait(true),
    threads: () => wait({ items: threads, more: false }),
    mark_read: () => wait(true),
    messages: (tid) => wait({ items: messages[tid] || [], more: false }),
    search_sms: (q) => wait({ items: threads.filter((t) => (t.body + t.name + t.address).toLowerCase().includes(q.toLowerCase())) }),
    contacts: (q) => wait({ items: contacts.filter((c) => (c.name + c.number).toLowerCase().includes((q || '').toLowerCase())) }),
    send_sms: () => wait({ ok: true }, 400),
    notifs: () => wait(notifs),
    dismiss: (k) => { notifs = notifs.filter((n) => n.key !== k); return wait(true); },
    dismiss_all: () => { notifs = []; return wait(true); },
    reply: () => wait({ ok: true }), notif_action: () => wait({ ok: true }),
    calls: () => wait({ items: calls }), dial: () => wait({ ok: true }),
    reject_call: () => wait(true), reject_call_sms: () => wait({ ok: true }),
    ring: (on) => { state.ringing = on; return wait(true); },
    media_cmd: () => wait(true),
    icon: () => wait(null), copy: () => wait(true),
    send_clipboard: () => wait({ ok: true, kind: 'text' }),
    send_clipboard_image: () => wait({ ok: true, kind: 'image' }),
    open_url_phone: () => wait(true),
    bank_summary: () => wait({
      total_balance: 48250000,
      today_in: 5000000, today_out: 1420000,
      month_in: 36500000, month_out: 18450000,
      accounts: [
        { bank: 'Blu Bank', bank_fa: 'بلو بانک', card: '4821', balance: 24800000, date: now - 30 * min },
        { bank: 'Bank Mellat', bank_fa: 'بانک ملت', card: '9032', balance: 23450000, date: now - 2 * min },
      ],
      daily: [
        { label: 'Tue', in: 0, out: 850000 }, { label: 'Wed', in: 4000000, out: 1200000 },
        { label: 'Thu', in: 0, out: 640000 }, { label: 'Fri', in: 0, out: 2100000 },
        { label: 'Sat', in: 8500000, out: 980000 }, { label: 'Sun', in: 0, out: 1650000 },
        { label: 'Mon', in: 5000000, out: 1420000 },
      ],
      transactions: [
        { bank: 'Bank Mellat', bank_fa: 'بانک ملت', type: 'out', amount: 125000, balance: 23450000, date: now - 2 * min, snippet: 'خرید · مبلغ 1,250,000 ریال · مانده 234,500,000 ریال' },
        { bank: 'Blu Bank', bank_fa: 'بلو بانک', type: 'in', amount: 5000000, balance: 24800000, date: now - 30 * min, snippet: 'واریز · مبلغ 50,000,000 ریال · موجودی 248,000,000 ریال' },
      ],
    }),
    set_ringer: (m) => { state.info.ringer = m; return wait({ ok: true }); },
    set_volume: (s, v) => { if (s === 'ring') state.info.vol_ring = v; else state.info.vol_media = v; return wait(true); },
    set_scratchpad: (t) => { state.settings.scratchpad = t; return wait(true); },
    capture_photo: () => wait({ ok: true }),
    mirror_start: () => wait({ ok: true }),
    mirror_stop: () => wait(true),
    ctrl_tap: () => wait(true),
    ctrl_swipe: () => wait(true),
    ctrl_nav: () => wait(true),
    ctrl_text: () => wait(true),
    ctrl_key: () => wait(true),
    open_accessibility: () => wait({ ok: true }),
    launch_scrcpy: () => wait({ ok: false }),
    open_photo_sync: () => wait(true),
    otp_history: () => wait(state.otps),
    transfers: () => wait(transfers), pick_files: () => wait({ ok: true, count: 0 }),
    send_file_b64: () => wait({ ok: true }), open_file: () => wait(true), reveal_file: () => wait(true), open_downloads: () => wait(true),
    photos: () => wait({ items: [], more: false }), photo_thumb: () => wait({ jpg: '' }), fetch_photo: () => wait({ ok: true }),
    test_toast: () => wait({ ok: true, blocked: null }),
    snooze: (m) => { state.snoozed = m > 0; return wait(state); },
    export_diagnostics: () => wait({ ok: true, path: 'pol-diagnostics.txt' }),
    set_setting: (k, v) => {
      if (k === 'mute_app') {
        const m = new Set(state.settings.muted_apps); v.muted ? m.add(v.pkg) : m.delete(v.pkg); state.settings.muted_apps = [...m];
      } else state.settings[k] = v;
      return wait(state);
    },
  } };
  window.dispatchEvent(new Event('pywebviewready'));
})();
