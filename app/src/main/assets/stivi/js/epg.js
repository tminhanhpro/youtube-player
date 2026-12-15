/* STivi - lich chuong trinh (EPG, B14): doc data/epg.json, tra ve "Dang phat" / "Tiep theo" cho mot kenh.
 * Cung file nay chay duoc tren Node de tools/build_epg.js dung chung cach doi ten/khoa kenh va doc XMLTV. Chi dung ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};

  function norm(name) {
    var s = String(name == null ? '' : name).toLowerCase().replace(/đ/g, 'd');
    if (s.normalize) s = s.normalize('NFD').replace(/[̀-ͯ]/g, '');
    return s.replace(/[^a-z0-9]+/g, '');
  }
  /** Khoa de gan lich vao kenh: ma tvg-id neu co, khong thi ten da chuan hoa (bo dau, bo ky tu la). */
  function key(ch) { return ch.tvgId ? 'id:' + ch.tvgId : 'n:' + norm(ch.name); }

  /** "20261215203000 +0700" -> giay epoch (UTC). Khong co mui gio thi coi la UTC. */
  function parseTime(t) {
    var m = /^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?\s*([+-])?(\d{2})?(\d{2})?/.exec(String(t || '').trim());
    if (!m) return 0;
    var sec = Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +(m[6] || 0)) / 1000;
    if (m[7]) sec -= (m[7] === '-' ? -1 : 1) * ((+(m[8] || 0)) * 3600 + (+(m[9] || 0)) * 60);
    return sec;
  }
  function unesc(s) { return String(s).replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&#(\d+);/g, function (a, n) { return String.fromCharCode(+n); }).replace(/&amp;/g, '&').replace(/\s+/g, ' ').trim(); }

  /** Doc XMLTV (khong can thu vien): {names:{idKenh:[ten hien thi]}, progs:{idKenh:[[bat dau, ket thuc, tieu de]]}}. */
  function parseXmltv(xml) {
    var names = {}, progs = {}, m, re;
    re = /<channel\s+id="([^"]*)"[^>]*>([\s\S]*?)<\/channel>/g;
    while ((m = re.exec(xml))) {
      var id = unesc(m[1]), dn = /<display-name[^>]*>([\s\S]*?)<\/display-name>/g, d;
      names[id] = names[id] || [];
      while ((d = dn.exec(m[2]))) names[id].push(unesc(d[1]));
    }
    re = /<programme\s+([^>]*)>([\s\S]*?)<\/programme>/g;
    while ((m = re.exec(xml))) {
      var a = m[1], st = /start="([^"]*)"/.exec(a), en = /stop="([^"]*)"/.exec(a), ch = /channel="([^"]*)"/.exec(a), ti = /<title[^>]*>([\s\S]*?)<\/title>/.exec(m[2]);
      if (!st || !en || !ch || !ti) continue;
      var s = parseTime(st[1]), e = parseTime(en[1]);
      if (!s || e <= s) continue;
      var cid = unesc(ch[1]); (progs[cid] = progs[cid] || []).push([s, e, unesc(ti[1])]);
    }
    for (var k in progs) progs[k].sort(function (x, y) { return x[0] - y[0]; });
    return { names: names, progs: progs };
  }

  /** Tim chuong trinh dang phat va ke tiep trong danh sach da sap xep. nowSec: giay epoch. */
  function nowNext(list, nowSec) {
    var r = { now: null, next: null };
    if (!list) return r;
    for (var i = 0; i < list.length; i++) {
      var p = list[i];
      if (p[0] <= nowSec && nowSec < p[1]) { r.now = p; r.next = list[i + 1] || null; return r; }
      if (p[0] > nowSec) { r.next = p; return r; }
    }
    return r;
  }

  /** E1: bo chuong trinh da ket thuc tu truoc nowSec - keepSec (mac dinh 1 gio), bo kenh het lich; tra ve doi tuong moi, khong sua d. */
  function prune(chans, nowSec, keepSec) {
    var lim = nowSec - (keepSec == null ? 3600 : keepSec), out = {}, k, i;
    for (k in chans) {
      var l = chans[k], keep = [];
      for (i = 0; i < l.length; i++) if (l[i][1] > lim) keep.push(l[i]);
      if (keep.length) out[k] = keep;
    }
    return out;
  }

  var data = null;
  ST.epg = {
    norm: norm, key: key, parseTime: parseTime, parseXmltv: parseXmltv, prune: prune, nowNext: nowNext,
    setData: function (d) { data = d && d.channels ? prune(d.channels, Date.now() / 1000) : null; },
    has: function () { return !!data; },
    forChannel: function (ch, nowSec) { return data ? nowNext(data[key(ch)], nowSec) : { now: null, next: null }; }
  };
})(typeof window !== 'undefined' ? window : global);
if (typeof module !== 'undefined') module.exports = (typeof window !== 'undefined' ? window : global).ST.epg;
