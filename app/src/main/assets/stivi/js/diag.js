/* STivi - thong tin may + nhat ky loi (E2): giup thu tren nhieu doi TV roi chup man hinh gui lai.
 * Nhat ky luu trong localStorage (stivi_log), toi da 30 dong, giu qua cac lan mo app. Chi dung ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};
  var MAX = 80, KEY = 'stivi_log';

  /** Doi Tizen dua theo phien ban Chromium trong User-Agent (xap xi, de doi chieu khi thu TV that). */
  function tizenFromUA(ua) {
    var m = /Chrome\/(\d+)/.exec(String(ua || '')); if (!m) return { chrome: 0, label: 'không rõ' };
    var c = +m[1], t = c >= 108 ? 'Tizen 8.0+ (2023+)' : c >= 94 ? 'Tizen 7.0 (2022)' : c >= 85 ? 'Tizen 6.5 (2021)' : c >= 76 ? 'Tizen 6.0 (2020)' : c >= 69 ? 'Tizen 5.5 (2020)' : c >= 56 ? 'Tizen 5.0 (2019)' : 'Tizen cũ hơn 5.0';
    return { chrome: c, label: t };
  }
  function two(n) { return (n < 10 ? '0' : '') + n; }
  function stamp(ms) { var d = new Date(ms); return two(d.getDate()) + '/' + two(d.getMonth() + 1) + ' ' + two(d.getHours()) + ':' + two(d.getMinutes()); }
  function clip(s, n) { s = String(s == null ? '' : s).replace(/\s+/g, ' '); return s.length > n ? s.slice(0, n - 1) + '…' : s; }

  /** Them 1 dong vao mang nhat ky (moi nhat o cuoi), cat con toi da `max`. Thuan ham, khong dung localStorage. */
  function push(list, kind, text, nowMs, max) {
    var out = (list || []).slice(); out.push({ t: nowMs, k: clip(kind, 20), x: clip(text, 240) });
    return out.length > (max || MAX) ? out.slice(out.length - (max || MAX)) : out;
  }
  function read() { try { var a = JSON.parse(W.localStorage.getItem(KEY) || '[]'); return a && a.length != null ? a : []; } catch (e) { return []; } }
  function write(a) { try { W.localStorage.setItem(KEY, JSON.stringify(a)); } catch (e) { } }

  function safe(fn, dflt) { try { var v = fn(); return v == null || v === '' ? dflt : v; } catch (e) { return dflt; } }
  /** Cac dong thong tin may; ctx: {version, engines[], playerState, channels, source}. */
  function lines(ctx) {
    ctx = ctx || {};
    var ua = safe(function () { return W.navigator.userAgent; }, ''), z = tizenFromUA(ua), L = [];
    L.push(['Phiên bản STivi', ctx.version || '?']);
    L.push(['Đời TV (ước lượng)', z.label + (z.chrome ? ' · Chromium ' + z.chrome : '')]);
    L.push(['Model', safe(function () { return W.webapis.productinfo.getModel(); }, 'không đọc được')]);
    L.push(['Firmware', safe(function () { return W.webapis.productinfo.getFirmware(); }, 'không đọc được')]);
    L.push(['Bộ phát có sẵn', (ctx.engines && ctx.engines.length ? ctx.engines.join(', ') : 'không có')]);
    L.push(['Trạng thái phát', ctx.playerState || '?']);
    L.push(['Danh sách', (ctx.channels || 0) + ' kênh · nguồn ' + (ctx.source || '?')]);
    var mem = safe(function () { return W.performance.memory; }, null);
    L.push(['Bộ nhớ JS', mem ? Math.round(mem.usedJSHeapSize / 1048576) + ' / ' + Math.round(mem.jsHeapSizeLimit / 1048576) + ' MB' : 'không đo được']);
    var ls = safe(function () { var n = 0, i, k; for (i = 0; i < W.localStorage.length; i++) { k = W.localStorage.key(i); n += k.length + (W.localStorage.getItem(k) || '').length; } return Math.round(n / 1024) + ' KB'; }, 'không đọc được');
    L.push(['Dữ liệu lưu trong app', ls]);
    L.push(['Màn hình', safe(function () { return W.innerWidth + '×' + W.innerHeight; }, '?')]);
    L.push(['Mạng', safe(function () { return W.navigator.onLine ? 'có' : 'mất kết nối'; }, '?')]);
    return L;
  }

  /* ---- danh sach kenh de nghi LOAI (giu rieng, khong bi nhat ky day mat) ---- */
  var LKEY = 'stivi_loai';
  var CU = /(Hà Giang|Yên Bái|Bắc Kạn|Vĩnh Phúc|Hòa Bình|Hoà Bình|Bắc Giang|Thái Bình|Hải Dương|Hà Nam|Nam Định|Quảng Bình|Quảng Nam|Kon Tum|Bình Định|Ninh Thuận|Đắk Nông|Phú Yên|Bình Thuận|Bình Dương|Bà Rịa|Vũng Tàu|Bình Phước|Long An|Sóc Trăng|Hậu Giang|Bến Tre|Trà Vinh|Tiền Giang|Bạc Liêu|Kiên Giang)/i;
  function lyDo(name) { var m = CU.exec(String(name || '').normalize ? String(name || '').normalize('NFC') : name); return m ? 'tỉnh ' + m[1] + ' đã sáp nhập, kênh đã mất' : 'mọi link đều không phát được'; }
  function loai() { try { return JSON.parse(W.localStorage.getItem(LKEY) || '{}') || {}; } catch (e) { return {}; } }
  function saveLoai(o) { try { W.localStorage.setItem(LKEY, JSON.stringify(o)); } catch (e) { } }

  ST.diag = {
    lyDo: lyDo,
    boList: function () { try { return JSON.parse(W.localStorage.getItem('stivi_bo') || '[]') || []; } catch (e) { return []; } },
    bo: function (name) { var a = ST.diag.boList(); if (a.indexOf(name) < 0) { a.push(name); try { W.localStorage.setItem('stivi_bo', JSON.stringify(a)); } catch (e) { } } },
    loaiNames: function (seed, dot) { try { if (dot && W.localStorage.getItem('stivi_dot') !== dot) { W.localStorage.removeItem('stivi_loai'); W.localStorage.removeItem('stivi_seed'); W.localStorage.setItem('stivi_dot', dot); } if (seed && !W.localStorage.getItem('stivi_seed')) { var o = loai(); seed.forEach(function (n) { if (!o[n]) o[n] = { t: Date.now(), n: 1, x: n + ' · cần kiểm tra lại' }; }); saveLoai(o); W.localStorage.setItem('stivi_seed', '1'); } } catch (e) { } return Object.keys(loai()); },
    addLoai: function (name, detail) { var o = loai(), c = o[name] || { n: 0 }; o[name] = { t: Date.now(), n: c.n + 1, x: clip(name + ' · ' + lyDo(name) + ' · lỗi ' + (c.n + 1) + ' lần · ' + detail, 240) }; saveLoai(o); },
    removeLoai: function (name) { var o = loai(); if (o[name]) { delete o[name]; saveLoai(o); } },
    loaiEntries: function () { var o = loai(); return Object.keys(o).map(function (k) { return { t: o[k].t, k: 'LOẠI', x: o[k].x }; }).sort(function (a, b) { return b.t - a.t; }); },
    tizenFromUA: tizenFromUA, stamp: stamp, push: push, lines: lines,
    log: function (kind, text) { write(push(read(), kind, text, Date.now(), MAX)); },
    entries: read, clear: function () { write([]); }
  };
})(typeof window !== 'undefined' ? window : global);
if (typeof module !== 'undefined') module.exports = (typeof window !== 'undefined' ? window : global).ST.diag;
