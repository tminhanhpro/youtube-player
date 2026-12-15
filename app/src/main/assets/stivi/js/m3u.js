/* STivi - doc M3U, chuan hoa, bo trung, danh so, chia nhom (buoc A3-A6, A9-A10 cua ke hoach).
 * Dung chung cho app TV (window.ST.m3u) va cong cu may tinh (node: require('./m3u.js')).
 * Chi dung cu phap ES5 (Tizen 5.0 ~ Chromium 56). */
(function (root) {
  'use strict';

  /* ---------- chuan hoa chu ---------- */
  function norm(s) {                       // bo dau tieng Viet, chu thuong, bo ky tu dac biet -> dung de tim kiem va so trung
    var t = String(s == null ? '' : s).toLowerCase();
    try { t = t.normalize('NFD'); } catch (e) { }
    t = t.replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd');
    return t.replace(/[^a-z0-9]+/g, ' ').replace(/^ +| +$/g, '');
  }
  function cleanSpaces(s) { return String(s == null ? '' : s).replace(/[\u00a0\u200b\ufeff]/g, ' ').replace(/\s+/g, ' ').replace(/^ +| +$/g, ''); }

  /** Ten nhom de HIEN THI: bo bieu tuong / co / dau '|' o dau; van giu ten goc lam khoa nhom. */
  function groupLabel(raw) {
    var parts = String(raw == null ? '' : raw).split('|'), out = '';
    for (var i = 0; i < parts.length && !out; i++) {
      // bo moi ky tu khong phai chu/so (emoji, co = cap ky tu thay the, dau cau) o dau va cuoi
      var p = cleanSpaces(parts[i]).replace(/^[^0-9A-Za-z\u00c0-\u1ef9]+/, '').replace(/[^0-9A-Za-z\u00c0-\u1ef9)]+$/, '');
      if (p) out = p;
    }
    return out || 'Khác';
  }

  /** Ten kenh "goc" de gop kenh cung ten: bo HD/FHD/SD/4K thua. */
  function baseName(name) {
    var n = norm(name).replace(/\b(fhd|uhd|hd|sd|4k|hevc|h265|h264)\b/g, ' ');
    return n.replace(/\s+/g, ' ').replace(/^ +| +$/g, '');
  }

  /* ---------- chuan hoa link de so trung ---------- */
  var VOLATILE = /^(token|tokenid|t|e|exp|expires|expire|expiry|sig|signature|hash|hdnts|hdnea|session|sessionid|sid|uid|rand|random|r|ts|time|timestamp|_|nocache|cb|cachebust|vid_ts|key_id|auth)$/i;
  function urlKey(u) {
    u = String(u || '').replace(/^\s+|\s+$/g, '').replace(/#.*$/, '');
    var m = /^([a-z][a-z0-9+.-]*):\/\/([^\/?]*)([^?]*)(\?(.*))?$/i.exec(u);
    if (!m) return u;
    var q = '';
    if (m[5]) {
      var keep = m[5].split('&').filter(function (kv) { return kv && !VOLATILE.test(kv.split('=')[0]); });
      keep.sort(); q = keep.length ? '?' + keep.join('&') : '';
    }
    return m[1].toLowerCase() + '://' + m[2].toLowerCase() + m[3] + q;
  }

  /* ---------- doc M3U ---------- */
  var RE_INF = /^#EXTINF:\s*(-?[\d.]+)?((?:\s*[A-Za-z0-9_.:-]+="[^"]*")*)\s*,(.*)$/;   // chiu duoc thuoc tinh dinh lien nhau, khong co khoang trang
  var RE_ATTR = /([A-Za-z0-9_.:-]+)="([^"]*)"/g;

  function parseAttrs(s) {
    var o = {}, m;
    RE_ATTR.lastIndex = 0;
    while ((m = RE_ATTR.exec(s))) o[m[1].toLowerCase()] = m[2];
    return o;
  }

  /** parse(text) -> { header:{}, channels:[...], skipped:[{name,reason,line}] }. Khong nem loi voi du lieu xau. */
  function parse(text) {
    text = String(text == null ? '' : text).replace(/^\ufeff/, '');
    var lines = text.split(/\r\n|\r|\n/), res = { header: {}, channels: [], skipped: [] }, cur = null;

    function drop(reason) { if (cur) { res.skipped.push({ name: cur.name, reason: reason, line: cur.line }); cur = null; } }

    for (var i = 0; i < lines.length; i++) {
      var ln = lines[i].replace(/^\s+|\s+$/g, '');
      if (!ln) continue;

      if (ln.indexOf('#EXTM3U') === 0) { res.header = parseAttrs(ln); continue; }

      if (ln.indexOf('#EXTINF') === 0) {
        drop('không có link');                                   // the truoc do khong co link: bo, khong lam lech kenh ke tiep
        var m = RE_INF.exec(ln), attrs, name;
        if (m) { attrs = parseAttrs(m[2] || ''); name = m[3]; }
        else { var c = ln.indexOf(','); attrs = parseAttrs(c < 0 ? ln : ln.slice(0, c)); name = c < 0 ? '' : ln.slice(c + 1); }
        name = cleanSpaces(name) || cleanSpaces(attrs['tvg-name']) || '';
        var gRaw = cleanSpaces(attrs['group-title']);
        cur = { name: name, url: '', logo: cleanSpaces(attrs['tvg-logo']), tvgId: cleanSpaces(attrs['tvg-id']),
                groupKey: gRaw, group: groupLabel(gRaw), ua: '', referer: '', manifest: '', licType: '', licKey: '', line: i + 1 };
        continue;
      }

      if (ln.charAt(0) === '#') {                                 // tuy chon rieng tung kenh; moi dong ghi chu khac (vd #-----VTV-----#) bo qua
        if (!cur) continue;
        var up = ln.toUpperCase();
        if (up.indexOf('#EXTVLCOPT:') === 0) {
          var kv = ln.slice(11), e = kv.indexOf('='), k = kv.slice(0, e).toLowerCase(), v = kv.slice(e + 1);
          if (e > 0 && (k === 'http-user-agent')) cur.ua = v;
          else if (e > 0 && (k === 'http-referrer' || k === 'http-referer')) cur.referer = v;
        } else if (up.indexOf('#KODIPROP:') === 0) {
          var kv2 = ln.slice(10), e2 = kv2.indexOf('='), k2 = kv2.slice(0, e2).toLowerCase(), v2 = kv2.slice(e2 + 1);
          if (e2 > 0) {
            if (k2.indexOf('manifest_type') >= 0) cur.manifest = v2;
            else if (k2.indexOf('license_type') >= 0) cur.licType = v2;
            else if (k2.indexOf('license_key') >= 0) cur.licKey = v2;
          }
        }
        continue;
      }

      // dong link
      if (!cur) continue;                                          // link mo coi, khong co EXTINF
      if (!/^https?:\/\//i.test(ln)) { drop('link không phải http(s)'); continue; }
      cur.url = ln;
      if (!cur.name) { drop('thiếu tên kênh'); continue; }
      delete cur.line;
      res.channels.push(cur); cur = null;
    }
    drop('không có link');
    return res;
  }

  /* ---------- gop, bo trung, danh so, chia nhom ---------- */
  /** build(listOfParsedChannels) -> { channels:[{n,name,url,backups[],logo,group,groupKey,tvgId,ua,referer,manifest,drm,needsHeader}], groups:[{key,label,count}], stats }.
   *  - Cung link (sau khi bo tham so phien) -> chi giu 1.
   *  - Cung ten (bo HD/SD) nhung khac link -> giu lam link du phong cua kenh do.
   *  - So kenh 1..N theo thu tu xuat hien. */
  function build(list) {
    var byUrl = {}, byName = {}, out = [], dupUrl = 0, merged = 0, i, c;
    for (i = 0; i < list.length; i++) {
      c = list[i];
      var uk = urlKey(c.url);
      if (byUrl[uk]) { dupUrl++; continue; }
      byUrl[uk] = 1;
      var bn = baseName(c.name), key = bn;                 // gop theo ten ke ca khac nhom (VTV1 o nhom VTV va o nhom Truyen Hinh la mot kenh); nhom lay theo nguon dau tien
      var hit = bn && byName[key];
      if (hit) { hit.backups.push(c.url); merged++; continue; }
      if (c.backupOnly) continue;                          // nguon phu (extraUrls): chi lam link du phong cho kenh da co, khong them kenh moi
      var ch = {
        n: 0, name: cleanSpaces(c.name), url: c.url, backups: [], logo: c.logo || '', group: c.group || 'Khác', groupKey: c.groupKey || '',
        tvgId: c.tvgId || '', ua: c.ua || '', referer: c.referer || '', manifest: c.manifest || '',
        drm: !!(c.licType || c.licKey), needsHeader: !!(c.ua || c.referer)
      };
      if (bn) byName[key] = ch;
      out.push(ch);
    }
    var groups = [], gi = {};
    for (i = 0; i < out.length; i++) {
      out[i].n = i + 1;
      var gk = out[i].group;
      if (gi[gk] === undefined) { gi[gk] = groups.length; groups.push({ key: gk, label: gk, count: 0 }); }
      groups[gi[gk]].count++;
    }
    return { channels: out, groups: groups, stats: { input: list.length, dupUrl: dupUrl, merged: merged, output: out.length } };
  }

  /** D5+: noi dung la M3U (extra = mang kenh da parse de gop them) (bat dau #EXTM3U) -> {channels, groups} da chuan hoa/bo trung/chia nhom; khong phai M3U -> null; M3U khong co kenh -> {channels: []}. */
  function fromText(text, extra) {
    var t = String(text == null ? '' : text).replace(/^\uFEFF/, '').replace(/^\s+/, '');
    if (t.indexOf('#EXTM3U') !== 0) return null;
    var b = build(parse(t).channels.concat(extra || []));   // extra: kenh phu (da parse) gop vao sau, thanh link du phong / kenh bo sung
    return { channels: b.channels, groups: b.groups };
  }

  var api = { fromText: fromText, parse: parse, build: build, norm: norm, groupLabel: groupLabel, baseName: baseName, urlKey: urlKey };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else { root.ST = root.ST || {}; root.ST.m3u = api; root.ST.norm = norm; }
})(typeof window !== 'undefined' ? window : this);
