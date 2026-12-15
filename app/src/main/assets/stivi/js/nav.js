/* STivi - tinh toan doi kenh (tach rieng de kiem thu duoc). Chi dung ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};
  ST.nav = {
    /** Chi so kenh sau khi nhay d buoc, di vong tron (kenh cuoi -> kenh dau). */
    wrap: function (idx, d, n) { if (n <= 0) return -1; return ((idx + d) % n + n) % n; },
    /** Bo gom phim so: bam 1, 2 -> doi 2 giay khong bam them -> commit(12). Du 4 chu so hoac bam OK thi commit ngay. Back huy.
     *  opts: { wait, max, onChange(buf), onCommit(num), timers:{set,clear} } */
    numpad: function (opts) {
      var set = (opts.timers && opts.timers.set) || W.setTimeout, clr = (opts.timers && opts.timers.clear) || W.clearTimeout;
      var wait = opts.wait || 2000, max = opts.max || 4, buf = '', t = 0;
      function end(commit) { clr(t); t = 0; var b = buf; buf = ''; if (opts.onChange) opts.onChange(''); if (commit && b && opts.onCommit) opts.onCommit(parseInt(b, 10)); }
      return {
        digit: function (d) {
          if (buf.length >= max) return;
          buf += String(d); clr(t);
          if (opts.onChange) opts.onChange(buf);
          if (buf.length >= max) end(true); else t = set(function () { t = 0; end(true); }, wait);
        },
        commit: function () { end(true); },
        cancel: function () { end(false); },
        active: function () { return buf.length > 0; },
        value: function () { return buf; }
      };
    },
    /** Loc kenh theo nhom (B8). key rong -> tat ca. Tra {idx:[chi so goc], list:[kenh]} de map tu dong dang chon ve kenh that. */
    groupView: function (channels, key) {
      var idx = [], list = [];
      for (var i = 0; i < channels.length; i++) if (!key || channels[i].groupKey === key) { idx.push(i); list.push(channels[i]); }
      return { idx: idx, list: list };
    },
    /** Loc kenh theo ham tuy y (vd: yeu thich, B9). Cung dang tra ve voi groupView. */
    filterView: function (channels, fn) {
      var idx = [], list = [];
      for (var i = 0; i < channels.length; i++) if (fn(channels[i])) { idx.push(i); list.push(channels[i]); }
      return { idx: idx, list: list };
    },
    /** Bat/tat phan tu trong tap hop (object key->true). Tra true neu vua them. */
    toggleKey: function (set, key) { if (set[key]) { delete set[key]; return false; } set[key] = true; return true; },
    /** Nhom ke tiep/truoc: -1 = Tat ca, 0..n-1 = nhom; di vong tron qua "Tat ca". */
    cycleGroup: function (sel, d, n) { var m = n + 1; return ((sel + 1 + d) % m + m) % m - 1; },
    /** Vi tri cua kenh goc gi trong view (-1 neu khong co). */
    posIn: function (viewIdx, gi) { for (var i = 0; i < viewIdx.length; i++) if (viewIdx[i] === gi) return i; return -1; },
    /** Nhan OK ngan / giu (C11). down() goi moi lan keydown (ke ca lap), up() goi khi nha phim.
     *  Giu >= ms (dem bang hen gio, khong phu thuoc TV co lap phim hay khong) -> onLong 1 lan; nha ra thi chi onShort neu chua giu du lau.
     *  opts: { ms, onShort, onLong, timers:{set,clear} } */
    longPress: function (opts) {
      var set = (opts.timers && opts.timers.set) || W.setTimeout, clr = (opts.timers && opts.timers.clear) || W.clearTimeout;
      var ms = opts.ms || 700, t = 0, held = false, fired = false;
      return {
        down: function () {
          if (held) return; held = true; fired = false;
          t = set(function () { t = 0; fired = true; if (opts.onLong) opts.onLong(); }, ms);
        },
        up: function () {
          if (!held) return; clr(t); t = 0; var f = fired; held = false; fired = false;
          if (!f && opts.onShort) opts.onShort();
        },
        cancel: function () { clr(t); t = 0; held = false; fired = false; },
        held: function () { return held; },
        fired: function () { return fired; }
      };
    },
    /** Chi so kenh co link url (-1 neu khong co) - dung de mo lai dung kenh cuoi (B11). */
    findByUrl: function (channels, url) { if (!url) return -1; for (var i = 0; i < channels.length; i++) if (channels[i].url === url) return i; return -1; },
    /** Tu bo qua kenh loi (B12): kenh tiep theo theo huong dir, hoac -1 neu da bo qua >= max kenh lien tiep / chi co 1 kenh. */
    skipTarget: function (idx, dir, n, run, max) { if (n < 2 || run >= max) return -1; return ((idx + (dir < 0 ? -1 : 1)) % n + n) % n; },
    /** Doi ten kenh sang day phim so kieu dien thoai cu (T9), bo dau tieng Viet: "VTV3" -> "8883", "Phim HBO" -> "74460426". Ky tu la -> '0'. */
    t9: function (name) {
      var map = { a: 2, b: 2, c: 2, d: 3, e: 3, f: 3, g: 4, h: 4, i: 4, j: 5, k: 5, l: 5, m: 6, n: 6, o: 6, p: 7, q: 7, r: 7, s: 7, t: 8, u: 8, v: 8, w: 9, x: 9, y: 9, z: 9 };
      var s = String(name == null ? '' : name).toLowerCase().replace(/đ/g, 'd');
      if (s.normalize) s = s.normalize('NFD').replace(/[\u0300-\u036f]/g, '');
      var out = '';
      for (var i = 0; i < s.length; i++) { var c = s.charAt(i); out += map[c] !== undefined ? map[c] : (c >= '0' && c <= '9' ? c : '0'); }
      return out;
    },
    /** Tim kenh theo day so T9 q (khop o bat ky dau trong ten). q rong -> tat ca. */
    searchView: function (channels, q) {
      var idx = [], list = [];
      for (var i = 0; i < channels.length; i++) if (!q || ST.nav.t9(channels[i].name).indexOf(q) >= 0) { idx.push(i); list.push(channels[i]); }
      return { idx: idx, list: list };
    },
    /** Tu thu lai khi kenh loi (C9): do tre truoc lan thu thu n (1..max): 2s, 4s, 8s; het so lan -> -1. */
    retryDelay: function (n, max) { max = max || 3; if (n < 1 || n > max) return -1; return 2000 * Math.pow(2, n - 1); },
    /** Phan loai loi phat (C10): tra {title, hint} tieng Viet theo nguyen nhan. detail = chuoi loi tu player, online = navigator.onLine. */
    errorInfo: function (detail, online) {
      var d = String(detail || '').toLowerCase();
      var T = 'Không phát được luồng này';        // moi kenh khong phat duoc deu bao cung 1 tieu de; dong goi y ben duoi neu ro nguyen nhan
      if (online === false) return { title: T, hint: 'TV đang mất mạng. Kiểm tra dây mạng hoặc Wi-Fi, có mạng lại app sẽ tự phát lại.' };
      if (/timeout|stall/.test(d)) return { title: T, hint: 'Kênh không phản hồi kịp: mạng yếu hoặc máy chủ kênh đang quá tải.' };
      if (/không có hình|error 4|not supported|unsupported/.test(d)) return { title: T, hint: 'TV không phát được loại luồng này.' };
      if (/prepare|open|error 2|http|ended/.test(d)) return { title: T, hint: 'Link kênh có thể đã hết hạn hoặc bị chặn.' };
      return { title: T, hint: 'Thử lại sau hoặc chọn kênh khác.' };
    },
    /** Gia tri ke tiep trong danh sach (di vong): cycle(['a','b','c'],'c') -> 'a'; khong co trong list -> phan tu dau. */
    cycle: function (list, cur) { var i = -1; for (var k = 0; k < list.length; k++) if (list[k] === cur) i = k; return list[(i + 1) % list.length]; },
    /** Kiem tra va chuan hoa channels.json tai tu link (D6). Hop le: co mang channels, moi kenh co name va url dang chuoi. Thieu n/groups thi tu dien. Loi -> null. */
    normalizeChannels: function (d) {
      if (!d || !d.channels || !d.channels.length || typeof d.channels.length !== 'number') return null;
      var chs = [], seen = {}, groups = [], gi = {}, i;
      for (i = 0; i < d.channels.length; i++) {
        var c = d.channels[i];
        if (!c || typeof c.name !== 'string' || typeof c.url !== 'string' || !c.url) continue;
        if (!c.n) c.n = i + 1;
        c.backups = c.backups || []; c.logo = c.logo || '';
        c.group = c.group || 'Khác'; c.groupKey = c.groupKey || c.group;
        chs.push(c);
        if (gi[c.groupKey] === undefined) { gi[c.groupKey] = groups.length; groups.push({ key: c.groupKey, label: c.group, count: 0 }); }
        groups[gi[c.groupKey]].count++;
      }
      return chs.length ? { channels: chs, groups: groups } : null;
    },
    /** So sanh phien ban kieu "1.2.10": tra -1 / 0 / 1 (so tung phan, thieu coi nhu 0, ky tu la -> 0). */
    compareVersion: function (a, b) {
      var x = String(a || '0').split('.'), y = String(b || '0').split('.'), n = Math.max(x.length, y.length), i;
      for (i = 0; i < n; i++) {
        var p = parseInt(x[i], 10) || 0, q = parseInt(y[i], 10) || 0;
        if (p !== q) return p < q ? -1 : 1;
      }
      return 0;
    },
    /** File thong tin ban moi {version, notes, url}: hop le thi tra {version, notes, url}, khong thi null. */
    parseUpdateInfo: function (d) {
      if (!d || typeof d.version !== 'string' || !/^\d+(\.\d+)*$/.test(d.version.replace(/^\s+|\s+$/g, ''))) return null;
      return { version: d.version.replace(/^\s+|\s+$/g, ''), notes: typeof d.notes === 'string' ? d.notes : '', url: typeof d.url === 'string' ? d.url : '' };
    },
    /** D5: file sources.json {sources:[{name,url}]} -> mang nguon hop le (name chuoi, url http/https), toi da 20; khong co -> null. */
    parseSources: function (d) {
      var a = d && d.sources, out = [], i;
      if (!a || typeof a.length !== 'number') return null;
      for (i = 0; i < a.length && out.length < 20; i++) {
        var s = a[i], u = s && typeof s.url === 'string' ? s.url.replace(/^\s+|\s+$/g, '') : '';
        if (s && typeof s.name === 'string' && s.name && /^https?:\/\//i.test(u)) out.push({ name: s.name, url: u });
      }
      return out.length ? out : null;
    },
    /** D5: nguon ke tiep khi bam OK, di vong: [Mac dinh (url rong)] + sources. curUrl khong co trong danh sach -> Mac dinh. */
    nextSource: function (sources, curUrl) {
      var all = [{ name: 'Mặc định', url: '' }].concat(sources || []), i, cur = 0;
      for (i = 0; i < all.length; i++) if (all[i].url === (curUrl || '')) cur = i;
      return all[(cur + 1) % all.length];
    },
    /** Gom nhieu lan bam lien tiep: chi chay fn(gia tri cuoi) sau `ms` ms khong bam them. */
    debounce: function (fn, ms, timers) {
      var set = (timers && timers.set) || W.setTimeout, clr = (timers && timers.clear) || W.clearTimeout, t = 0;
      var f = function () { var a = arguments; clr(t); t = set(function () { t = 0; fn.apply(null, a); }, ms); };
      f.cancel = function () { clr(t); t = 0; };
      f.pending = function () { return !!t; };
      return f;
    }
  };
})(typeof window !== 'undefined' ? window : global);
if (typeof module !== 'undefined') module.exports = (typeof window !== 'undefined' ? window : global).ST.nav;
