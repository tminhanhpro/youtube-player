/* STivi - dieu phoi man hinh xem. Buoc 3: nap channels.json + phat kenh dau (B4, B5). Buoc 4: doi kenh Len/Xuong, CH+/CH- (B6). Buoc 5: thanh thong tin kenh (C1, C2). Buoc 6: nhap so chuyen kenh (C3). Buoc 7: danh sach kenh truot trai, ao hoa (C4, C5). Buoc 8: loc danh sach theo nhom (Phai/Xanh la). Buoc 9: kenh yeu thich (phim Vang trong danh sach, nhom ao Yeu thich). Buoc 10: giu OK mo menu che do (C11). Buoc 11: nho kenh cuoi + Phai = kenh truoc do. Buoc 12: kenh loi - danh dau canh bao, tu bo qua (phim Do). Buoc 13: tim kenh theo ten bang phim so kieu T9 (phim Do trong danh sach). Buoc 14: lich chuong trinh EPG (data/epg.json, tuy chon). Buoc 15: muc cai dat trong menu giu OK. Buoc 16: dung/phat lai khi app xuong nen, ra soat Tizen. C9: tu thu lai khi loi, tang dan khoang cach. C10: thong bao loi tieng Viet theo nguyen nhan + OK de thu lai. C11: menu giu OK day du (tai lai danh sach, chat luong, ty le hinh, hen gio tat). C12: luu cai dat + phim theo bang phim cua dac ta. D1: nho bo phat (AVPlay/HTML5) da phat duoc tung kenh, cho chon bo phat. D6: lam moi danh sach tu link (data/config.json), bo nho dem + roi ve ban nhung. D7: bao co ban moi (updateUrl, khong ep cap nhat). D5: chon nguon tu sources.json. E3: man khoi dong + icon. E2: man thong tin may + nhat ky loi (js/diag.js).
 * Chi dung cu phap ES5 (Tizen 5.0 ~ Chromium 56). */
(function (W) {
  'use strict';
  var ST = W.ST, D = W.document, P = ST.player;

  var KEY = { LEFT: 37, UP: 38, RIGHT: 39, DOWN: 40, ENTER: 13, BACK: 10009, ESC: 27, RED: 403, BLUE: 406, GREEN: 404, YELLOW: 405, CHUP: 427, CHDOWN: 428 };
  var MODES = [['music', 'MUSIC, KARAOKE'], ['karaoke', 'KARAOKE'], ['youtube', 'STUBE'], ['stivi', 'STIVI']];

  function $(id) { return D.getElementById(id); }
  function show(id, on) { $(id).className = on ? '' : 'hidden'; }
  function ls(k, v) { try { if (v === undefined) return W.localStorage.getItem(k); W.localStorage.setItem(k, String(v)); } catch (e) { } return null; }

  var S = { channels: [], groups: [], idx: -1, want: -1, menuOpen: false, menuSel: 2, grp: -1, prev: -1, dir: 1, skipOn: false, skipRun: 0, fails: {}, retry: 0, aspect: 'auto', quality: 'auto', engine: 'auto', eng: {}, sleepMin: 0, sleepAt: 0, errShown: false, search: null, cfg: {}, extra: [], source: 'nhung', confirm: '', exitArm: false, exitAsk: false, exitSel: 0, startList: false, viewIdx: [], allGroups: [], fav: {} };   // grp: -1 = Tat ca; viewIdx = chi so goc cua cac kenh dang hien trong danh sach   // want = kenh dang cho phat (bam nhieu lan lien tiep)

  /* ---------- thong bao ---------- */
  var toastT = 0;
  function toast(msg, ms) { var t = $('toast'); t.textContent = msg; show('toast', true); clearTimeout(toastT); toastT = setTimeout(function () { show('toast', false); }, ms || 2500); }
  var splashDone = false;
  function hideSplash() { if (splashDone) return; splashDone = true; var sp = $('splash'); if (sp && sp.parentNode) sp.parentNode.removeChild(sp); }   // E3: go man khoi dong khi co hinh / co loi
  function say(msg) { var m = $('msg'); if (!msg) { show('msg', false); return; } m.innerHTML = msg; show('msg', true); }
  function spin(on, txt) { $('spinTxt').textContent = txt || ''; show('spin', on); $('screen').className = (on && !S.started) ? 'wp' : ''; }   // dang cho kenh len hinh lan dau: nen la wallpaper cua app
  function flashLabel(ch) { ST.info.show(ch, function () { return P.height(); }); }   // thanh thong tin 4 giay (C1, C2)

  /* ---------- nap danh sach kenh ---------- */
  /** Kenh phu nhung san (data/extra.m3u8, vd playlist QuanTV): doc 1 lan luc mo app, gop vao moi danh sach M3U tai tu link. Thieu file thi bo qua. */
  function loadExtra(cb) {
    var x = new XMLHttpRequest();
    x.open('GET', 'data/extra.m3u8', true); x.timeout = 8000;
    var done = function () { loadExtraUrls(cb); };
    x.onload = function () { try { if ((x.status >= 200 && x.status < 300) || (x.status === 0 && x.responseText)) S.extra = ST.m3u.parse(x.responseText).channels; } catch (e) { } done(); };
    x.onerror = x.ontimeout = function () { done(); };
    x.send();
  }
  /** Nguon phu tu link (data/config.json > extraUrls, vd gist / GitHub M3U): chi bo sung LINK DU PHONG cho kenh trung ten, khong them kenh moi.
   *  Co ban sao luu (localStorage) thi dung ngay va cap nhat ngam cho lan mo sau; lan dau chua co thi cho toi da 6 giay. Bo link udp:// (chi chay trong mang FPT) va link co user:pass@. */
  function hashStr(s) { var h = 0, i; for (i = 0; i < s.length; i++) h = ((h << 5) - h + s.charCodeAt(i)) | 0; return (h >>> 0).toString(36); }
  function loadExtraUrls(cb) {
    var urls = (S.cfg && S.cfg.extraUrls) || [], left = 0, fin = false, i;
    if (!urls.length) { cb(); return; }
    function finish() { if (fin) return; fin = true; cb(); }
    function add(text) {
      try {
        var chs = ST.m3u.parse(text).channels, ok = [], k;
        for (k = 0; k < chs.length; k++) { if (/^https?:\/\/[^\/]*@/i.test(chs[k].url)) continue; if (chs[k].licType || chs[k].licKey) continue; chs[k].backupOnly = true; ok.push(chs[k]); }
        S.extra = S.extra.concat(ok);
      } catch (e) { }
    }
    function one(url) {
      var key = 'stivi_xt_' + hashStr(url), cached = ls(key), x = new XMLHttpRequest();
      if (cached) add(cached); else left++;
      try {
        x.open('GET', url, true); x.timeout = 15000;
        x.onload = function () {
          var t = x.responseText, good = x.status >= 200 && x.status < 300 && t && t.indexOf('#EXTM3U') >= 0;
          if (good && t.length < 1500000) ls(key, t);
          if (!cached) { if (good) add(t); left--; if (left <= 0) finish(); }
        };
        x.onerror = x.ontimeout = function () { if (!cached) { left--; if (left <= 0) finish(); } };
        x.send();
      } catch (e) { if (!cached) { left--; } }
    }
    for (i = 0; i < urls.length && i < 6; i++) if (typeof urls[i] === 'string' && /^https?:\/\//i.test(urls[i])) one(urls[i]);
    if (left <= 0) { finish(); return; }
    W.setTimeout(finish, 6000);
  }
  function loadJson(url, cb) {
    var x = new XMLHttpRequest();
    x.open('GET', url, true); x.timeout = 10000;
    x.onload = function () {
      var t = x.responseText;
      if ((x.status >= 200 && x.status < 300) || (x.status === 0 && t)) {
        var m = ST.m3u && ST.m3u.fromText(t, S.extra);                      // link tro thang toi file M3U (vd gist tv.m3u8): doc luon, khong can channels.json
        if (m) { if (m.channels.length) cb(null, m); else cb(new Error('file M3U không có kênh')); return; }
        try { cb(null, JSON.parse(t)); } catch (e) { cb(new Error('file kênh bị hỏng')); }
      }
      else cb(new Error('HTTP ' + x.status));
    };
    x.onerror = function () { cb(new Error('không đọc được file')); };
    x.ontimeout = function () { cb(new Error('quá thời gian')); };
    x.send();
  }

  var FAVG = { key: '__fav', label: '★ Yêu thích' };
  function isFav(ch) { return !!S.fav[ch.url]; }
  function saveFav() { ls('stivi_fav', JSON.stringify(Object.keys(S.fav))); }

  function saveFails() { ls('stivi_fail', JSON.stringify(S.fails)); }
  function mark(ch) { return (isFav(ch) ? '★' : '') + ((S.fails[ch.url] || 0) >= 2 ? '⚠' : ''); }   // ⚠ = loi tu 2 lan lien tiep tro len
  var SKIP_MAX = 5, skipT = 0;

  /* ---------- nap danh sach: link tu quan ly (D6) -> ban sao da luu -> ban nhung ---------- */
  var REFRESH_MS = 6 * 3600 * 1000;
  function remoteUrl() { return (ls('stivi_remote') || (S.cfg && S.cfg.remoteUrl) || '').replace(/^\s+|\s+$/g, ''); }

  /* Dot sua link 15/12 (theo nhat ky loi tren TV). xoa: het link -> bo han. thay: link moi (thay toan bo link cu).
   * Ap dung cho moi nguon (M3U tai tu link, ban sao da luu, ban nhung). Doi `id` moi lan sua de TV lam lai danh sach kiem tra. */
  /* Mau link du phong: freem3u (TV da phat duoc), evgcdn/sonlatv (cung ma kenh voi mediatech nhung khong bi chan 403), tv360 (vmttv), toiyeuvietnam. */
  function fm(v) { return 'https://freem3u.xyz/api/live/play.m3u8?vid=' + v; }
  function evg(id) { return 'https://live-hq.evgcdn.net/live/' + id + '/chunklist.m3u8'; }
  function mtc(id) { return 'https://live.mediatech.vn/live/' + id + '/chunklist.m3u8'; }
  function tv360(slug) { return 'https://vmttv.dpdns.org/tv360/?id=' + slug; }
  function tyv(slug) { return 'https://toiyeuvietnam.dpdns.org/KhongKinhDoanhTrenLinkNay/' + slug + '/KenhCoBan.m3u8'; }
  function vtvgo(n) { return ['https://vmttv.dpdns.org/VTVGo/?sctv' + n, 'https://vtvgolive-sctvdrm.vtvdigital.vn/manifest/sctv' + n + '/master.m3u8', 'https://hoiquan.dpdns.org/VTVGo/?sctv' + n, tyv('sctv' + n), 'https://toiyeuvietnam.dpdns.org/OnliveTV/sctv' + n + '/Free.m3u8']; }
  var TNINH = [fm(72), tyv('tay-ninh-1'), tv360('tay-ninh-1'), evg('2851dd3d9016ac74d84b0c4a7a659f76891'), evg('2851dc2c9af68834814a89e61db0faee561')];   // evgcdn cua Tay Ninh chi co tieng, khong co hinh -> de cuoi
  var DOT = {
    id: '1512h',
    truoc: { 'TVB VIỆT NAM': 'ON Vie Giải Trí' },   // chuyen kenh toi ngay tren kenh khac
    giu: [],   // giu nguyen vi tri, loi cung khong keo len dau
    cuoi: ["KiX"],   // xuong cuoi danh sach, khong keo len dau nua
    dau: [],   // kenh loi can thu lai (da thu xong 15/12: tat ca deu phat duoc)
    xoa: ["Da Vinci", "SCTV5", "SCTV8", "SCTV10", "SCTV21", "SCTV Phim TH", "TH An Giang 2", "An Giang 2", "ON O2TV", "O2TV", "ON Phim Việt", "TH Tuyên Quang", "Tuyên Quang", "Thừa Thiên Huế"],
    thay: {
      "Thanh Hóa": ["https://freem3u.xyz/api/live/play.m3u8?vid=89"],
      "TH Thanh Hóa": ["https://freem3u.xyz/api/live/play.m3u8?vid=89"],
      "Hà Nội 2": ["https://freem3u.xyz/api/live/play.m3u8?vid=34"],
      "HanoiTV2 HD": ["https://freem3u.xyz/api/live/play.m3u8?vid=34"],
      "TH Hà Tĩnh": ["https://freem3u.xyz/api/live/play.m3u8?vid=58"],
      "TH Lai Châu": ["https://freem3u.xyz/api/live/play.m3u8?vid=68"],
      "TH Quảng Ninh 1": ["https://cdn.baoquangninh.vn/live/285f5e4256ea38d48eebdc6175909c847fe/chunklist.m3u8", "http://103.90.220.236/qtvlive/qnr1.m3u8"],
      "HTVC+": ["https://toiyeuvietnam.dpdns.org/KhongKinhDoanhTrenLinkNay/htvc/KenhCoBan.m3u8", "https://1011154949.vnns.net/CDN-FPT02/HTVC-PLUS-HD-1080p/playlist.m3u8", "https://freem3u.xyz/api/live/play.m3u8?vid=132"],
      "HTVC Du Lịch và Cuộc Sống": ["https://toiyeuvietnam.dpdns.org/KhongKinhDoanhTrenLinkNay/htvc-du-lich-cuoc-song/KenhCoBan.m3u8", "https://freem3u.xyz/api/live/play.m3u8?vid=133"],
      /* ---- 15/12 dot 2: kenh loi (nhat ky tren TV) ---- */
      "TH Quảng Ngãi": [fm(81), evg('285aaa79b4b265a457d81bb72bc32e2c114'), tyv('quang-ngai'), tv360('quang-ngai'), mtc('285aaa79b4b265a457d81bb72bc32e2c114')],
      "TH Hải Phòng 1": [fm(60), evg('285a4c99665fdf84e94956c66bc7dc7eb5d'), tyv('hai-phong'), tv360('hai-phong')],
      "TH Hải Phòng 3": [fm(59), evg('28548ca35823d41426d8b3da7ed82bdab13'), tyv('hai-phong-3'), tv360('hai-phong-3')],
      "TH Hưng Yên": [evg('285b6e443bc30734725a940da8b0629655b'), evg('285f5449d7d7d2946e0bd2d54b7e60f25a4'), tv360('hung-yen'), tyv('hung-yen')],
      "TH Ninh Bình": [evg('28597f8fd7ea5064d0f84ab00b3699dfd86'), evg('285391a08f01f83458793b293c5e9517265'), tyv('ninh-binh'), tv360('ninh-binh')],
      "TH Nghệ An": [fm(74), evg('2859591eef2e92249b682db021f4247c364'), tyv('nghe-an'), tv360('nghe-an')],
      "TH Phú Thọ": [tv360('phu-tho'), tyv('phu-tho'), evg('2856e81d201c99b4649b5c62f3cddad3881'), "https://live.fptplay53.net/fnxsd1/phutho_hls.smil/chunklist.m3u8"],
      "TH Sơn La": ['https://cdn.sonlatv.vn/live/28595222e707a364251b8724717894baa46/chunklist.m3u8', 'https://cdn.sonlatv.vn/live/285bfb76d0d7a3c4615b853fe7a698e150c/chunklist.m3u8', evg('28595222e707a364251b8724717894baa46'), tyv('son-la'), tv360('son-la')],
      "TH Cao Bằng": [fm(48), 'https://stream.thingnet.vn/live/smil:CRTV.smil/chunklist.m3u8', tyv('cao-bang'), tv360('cao-bang')],
      "TH Bắc Ninh": [evg('285acd5e43b501e4c21b0af4e55810625c8'), evg('285f5f227e988ab4445a2138091d3d62e8d'), tv360('bac-ninh'), tyv('bac-ninh')],
      "TH Thừa Thiên Huế": ['https://live.huetv.com.vn/TRT-Online/chunklist.m3u8', tv360('hue'), tyv('hue'), 'https://live.fptplay53.net/epzsd1/hue_hls.smil/chunklist.m3u8', 'https://live.huetv.com.vn/TRT-Online/playlist.m3u8'],
      "TH Vĩnh Long 5": [fm(91), tyv('vinh-long-5'), tv360('vinh-long-5'), 'https://dethich.pw/thvl5/index.m3u8', 'https://live.fptplay53.net/epzsd1/vinhlong5_vhls.smil/chunklist.m3u8'],
      "Vĩnh Long 5": [fm(91), tyv('vinh-long-5'), tv360('vinh-long-5'), 'https://dethich.pw/thvl5/index.m3u8'],
      "TH Tây Ninh 1": TNINH,
      "Tây Ninh": TNINH,
      "SCTV1": vtvgo(1), "SCTV3": vtvgo(3), "SCTV12": vtvgo(12), "SCTV14": vtvgo(14), "SCTV16": vtvgo(16), "SCTV18": vtvgo(18)
    }
  };

  function applyData(d) {
    var cfg = S.cfg || {}, bo = (cfg.boKenh || []).concat(ST.diag.boList(), DOT.xoa), cut = {}, bad = [], good = [], lo = cfg.kiemTra ? ST.diag.loaiNames(DOT.dau, DOT.id) : [];
    d.channels.forEach(function (c) {
      var k = c.groupKey, o = c, p;
      if (bo.indexOf(c.name) >= 0) { cut[k] = (cut[k] || 0) + 1; return; }
      if (DOT.thay.hasOwnProperty(c.name)) { o = {}; for (p in c) o[p] = c[p]; o.url = DOT.thay[c.name][0]; o.backups = DOT.thay[c.name].slice(1); o.ua = ''; o.referer = ''; c = o; }
      if (lo.indexOf(c.name) < 0 || DOT.cuoi.indexOf(c.name) >= 0 || DOT.giu.indexOf(c.name) >= 0) { good.push(o); return; }
      cut[k] = (cut[k] || 0) + 1; o = {}; for (p in c) o[p] = c[p]; o.groupKey = 'loi'; o.group = 'Cần kiểm tra'; bad.push(o);    // che do kiem tra: kenh loi len dau
    });
    var dau = bad.concat(good), giu = [], cuoi = [];
    dau.forEach(function (c) { (DOT.cuoi.indexOf(c.name) >= 0 ? cuoi : giu).push(c); });
    var xep = giu.concat(cuoi);
    Object.keys(DOT.truoc).forEach(function (ten) {
      var tim = function (n) { for (var i = 0; i < xep.length; i++) if (xep[i].name === n) return i; return -1; };
      var i = tim(ten); if (i < 0 || tim(DOT.truoc[ten]) < 0) return;
      var k = xep.splice(i, 1)[0]; xep.splice(tim(DOT.truoc[ten]), 0, k);
    });
    // Thu tu do nguoi dung sap xep (nut "Sap xep kenh"): luu theo ten kenh (trung ten thi them #2, #3...) trong localStorage 'stivi_order'; kenh moi chua co trong thu tu da luu xep xuong cuoi
    var kc = {}, keyed = xep.map(function (c) { var k = c.name; kc[k] = (kc[k] || 0) + 1; return { c: c, k: kc[k] > 1 ? k + '#' + kc[k] : k }; });
    S.defPos = {}; keyed.forEach(function (x, i) { S.defPos[x.k] = i; });
    S.defKeys = keyed.map(function (x) { return x.k; });
    try { if (ls('stivi_order_rst') !== DOT.id) { W.localStorage.removeItem('stivi_order'); W.localStorage.setItem('stivi_order_rst', DOT.id); } } catch (er) { }   // moi dot DOT.id moi: ve thu tu nhom mac dinh 1 lan (VTV1 = so 1)
    var ord = null; try { ord = JSON.parse(ls('stivi_order') || 'null'); } catch (eo) { ord = null; }
    if (ord && ord.length) {
      var pos = {}, known = [], unk = []; ord.forEach(function (k, i) { pos[k] = i; });
      keyed.forEach(function (x) { (pos.hasOwnProperty(x.k) ? known : unk).push(x); });
      known.sort(function (a, b) { return pos[a.k] - pos[b.k]; });
      keyed = known.concat(unk);
    }
    keyed = keyed.filter(function (x) { return x.c.groupKey === 'loi'; }).concat(keyed.filter(function (x) { return x.c.groupKey !== 'loi'; }));   // kenh dang kiem tra (nhom 'Can kiem tra') luon o dau, ke ca khi da sap xep thu tu rieng
    S.channels = keyed.map(function (x, i) { var o = {}, p; for (p in x.c) o[p] = x.c[p]; o.n = i + 1; o._k = x.k; return o; });   // danh so lai lien tuc 1..N
    S.groups = (bad.length ? [{ key: 'loi', label: 'Cần kiểm tra', count: bad.length }] : []).concat((d.groups || []).map(function (g) { var o = {}, p; for (p in g) o[p] = g[p]; if (cut[g.key]) o.count -= cut[g.key]; return o; }).filter(function (g) { return g.count !== 0; }));
    S.allGroups = S.groups.concat([FAVG]);
    try { S.fails = JSON.parse(ls('stivi_fail') || '{}') || {}; } catch (e0) { S.fails = {}; }
    var live = {}, fi, fk, dirty = false; for (fi = 0; fi < S.channels.length; fi++) live[S.channels[fi].url] = true;
    for (fk in S.fails) if (!live[fk]) { delete S.fails[fk]; dirty = true; }          // E1: bo dem loi cua kenh da bi go khoi danh sach (giu localStorage gon)
    if (dirty) saveFails();
    S.skipOn = ls('stivi_skip') === '1';
    try { var a = JSON.parse(ls('stivi_fav') || '[]'); S.fav = {}; for (var i = 0; i < a.length; i++) S.fav[a[i]] = true; } catch (e) { S.fav = {}; }
  }
  /** Tai channels.json tu link; hop le thi luu ban sao (stivi_remote_cache) va tra du lieu da chuan hoa. */
  function fetchRemote(cb) {
    var u = remoteUrl(); if (!u) { cb(new Error('chưa đặt link danh sách')); return; }
    loadJson(u, function (err, d) {
      var n = err ? null : ST.nav.normalizeChannels(d);
      if (!n) { cb(err || new Error('file danh sách không hợp lệ')); return; }
      try { W.localStorage.setItem('stivi_remote_cache', JSON.stringify(n)); } catch (e) { }   // qua lon / bi chan: van dung duoc ban vua tai
      ls('stivi_remote_at', Date.now()); cb(null, n);
    });
  }
  function readCache() { try { var c = JSON.parse(ls('stivi_remote_cache') || 'null'); return c && ST.nav.normalizeChannels(c); } catch (e) { return null; } }

  function loadChannels(cb) {
    loadJson('data/config.json', function (ce, cfg) {
      S.cfg = (!ce && cfg) || {};
      loadExtra(function () { loadChannels2(cb); });
    });
  }
  function loadChannels2(cb) {
    var cache = remoteUrl() ? readCache() : null;
    if (cache) { applyData(cache); S.source = 'link'; cb(null); return; }          // co ban sao tu link: dung ngay, mo app nhanh
    if (remoteUrl()) {                                                              // lan dau co link, chua co ban sao: tai truoc, loi thi ve ban nhung
      fetchRemote(function (re, rn) { if (!re) { applyData(rn); S.source = 'link'; cb(null); } else { ST.diag.log('Lỗi danh sách', 'lần đầu: ' + re.message); loadEmbedded(cb); } });
      return;
    }
    loadEmbedded(cb);
  }
  function loadEmbedded(cb) {
    loadJson('data/channels.json', function (err, d) {
      var n = err ? null : ST.nav.normalizeChannels(d);
      if (!n) { cb(err || new Error('danh sách kênh trống')); return; }
      applyData(n); S.source = 'nhung'; cb(null);
    });
  }
  /** Lam moi ngam khi mo app neu da qua 6 gio; cap nhat xong giu nguyen kenh dang xem. */
  function backgroundRefresh() {
    if (!remoteUrl()) return;
    if (Date.now() - (+ls('stivi_remote_at') || 0) < REFRESH_MS) return;
    fetchRemote(function (err, n) { if (!err) swapList(n, 'link', 'Đã cập nhật danh sách kênh'); });
  }
  function swapList(n, source, msg) {
    var cur = S.channels[S.idx] ? S.channels[S.idx].url : '';
    applyData(n); S.source = source;
    var i = ST.nav.findByUrl(S.channels, cur); S.want = -1; S.prev = -1; S.grp = -1;
    if (i >= 0) S.idx = i; else playIdx(0);                  // kenh dang xem con trong danh sach moi: giu nguyen, chi cap nhat chi so
    if (msg) toast(msg + ' (' + S.channels.length + ' kênh)');
  }


  /* ---------- D7: bao co ban moi (khong ep cap nhat) ---------- */
  var APP_VERSION = '1.0.0', UPD_MS = 24 * 3600 * 1000;
  function updateUrl() { return ((S.cfg && S.cfg.updateUrl) || '').replace(/^\s+|\s+$/g, ''); }
  function savedUpdate() { try { var u = JSON.parse(ls('stivi_upd') || 'null'); return u && ST.nav.compareVersion(u.version, APP_VERSION) > 0 ? u : null; } catch (e) { return null; } }
  function updateText(u) { return 'Có bản mới ' + u.version + (u.notes ? ': ' + u.notes : '') + (u.url ? ' · Tải tại: ' + u.url : ''); }
  /** Tai file thong tin ban moi; cb(err, info|null). Co ban moi hon thi nho lai, khong thi xoa. */
  function checkUpdate(cb) {
    var u = updateUrl(); if (!u) { cb(new Error('chưa đặt updateUrl')); return; }
    loadJson(u, function (err, d) {
      var inf = err ? null : ST.nav.parseUpdateInfo(d);
      if (!inf) { cb(err || new Error('file thông tin không hợp lệ')); return; }
      ls('stivi_upd_at', Date.now());
      if (ST.nav.compareVersion(inf.version, APP_VERSION) > 0) { ls('stivi_upd', JSON.stringify(inf)); cb(null, inf); }
      else { ls('stivi_upd', ''); cb(null, null); }
    });
  }
  /** Khi mo app (toi da 1 lan/24 gio): co ban moi chua bao thi hien thong bao 1 lan cho moi phien ban. */
  function backgroundUpdateCheck() {
    if (!updateUrl() || Date.now() - (+ls('stivi_upd_at') || 0) < UPD_MS) return;
    checkUpdate(function (err, inf) {
      if (err || !inf || ls('stivi_upd_seen') === inf.version) return;
      ls('stivi_upd_seen', inf.version); toast(updateText(inf), 9000);
    });
  }
  function updateAction() {
    var u = savedUpdate(); if (u) { toast(updateText(u), 9000); return; }
    toast('Đang kiểm tra bản mới…');
    checkUpdate(function (err, inf) {
      if (err) { ST.diag.log('Lỗi bản mới', err.message); toast('Không kiểm tra được bản mới (' + err.message + ')'); }
      else if (inf) toast(updateText(inf), 9000);
      else toast('Đang dùng bản mới nhất (' + APP_VERSION + ')');
      renderMenu();
    });
  }


  /* ---------- E2: thong tin may + nhat ky loi ---------- */
  function esc2(x) { return String(x).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;'); }
  function renderDiag() {
    var eng = []; if (P.hasAvplay()) eng.push('avplay'); try { if (D.createElement('video').canPlayType) eng.push('video'); } catch (e) { }
    var L = ST.diag.lines({ version: APP_VERSION, engines: eng, playerState: P.state(), channels: S.channels.length, source: S.source });
    var all = ST.diag.loaiEntries().concat(ST.diag.entries().slice().reverse()), off = Math.max(0, Math.min(S.diagOff || 0, Math.max(0, all.length - 8))), e = all.slice(off, off + 16), h = '<div class="dh">THÔNG TIN MÁY · NHẬT KÝ LỖI</div><div class="dc"><div class="dl">';
    L.forEach(function (r) { h += '<div><b>' + esc2(r[0]) + '</b>' + esc2(r[1]) + '</div>'; });
    h += '</div><div class="dg">';
    if (!e.length) h += '<div>Chưa có lỗi nào được ghi.</div>';
    e.forEach(function (x) { h += '<div><i>' + ST.diag.stamp(x.t) + '</i>[' + esc2(x.k) + '] ' + esc2(x.x) + '</div>'; });
    $('diag').innerHTML = h + '</div></div><div class="df">Mới nhất ở trên (' + (all.length ? (off + 1) + '–' + Math.min(all.length, off + 16) + ' / ' + all.length : '0') + ') · Lên/Xuống: cuộn · Chụp màn hình gửi lại · Đỏ: xóa · OK / Back: đóng</div>';
  }
  function openDiag(on) { S.diagOpen = on; if (on) renderDiag(); show('diag', on); }


  /* ---------- D5: chon nguon danh sach tu sources.json (file do ban quan ly tren GitHub, sua duoc bang dien thoai) ---------- */
  function sourcesUrl() { return ((S.cfg && S.cfg.sourcesUrl) || '').replace(/^\s+|\s+$/g, ''); }
  function curSourceName() { return ls('stivi_remote_name') || 'Mặc định'; }
  function dropRemoteCache() { try { W.localStorage.removeItem('stivi_remote_cache'); W.localStorage.removeItem('stivi_remote_at'); } catch (e) { } }
  function useSource(src) {
    var oldUrl = ls('stivi_remote') || '', oldName = ls('stivi_remote_name') || '';
    function revert(msg) { ls('stivi_remote', oldUrl); ls('stivi_remote_name', oldName); toast(msg); renderMenu(); }
    var oldCache = ls('stivi_remote_cache'), oldAt = ls('stivi_remote_at');
    function restoreCache() { try { if (oldCache) W.localStorage.setItem('stivi_remote_cache', oldCache); if (oldAt) W.localStorage.setItem('stivi_remote_at', oldAt); } catch (e) { } }
    dropRemoteCache(); ls('stivi_remote', src.url); ls('stivi_remote_name', src.url ? src.name : '');
    toast('Đang nạp nguồn "' + src.name + '"…');
    if (!remoteUrl()) {                                           // Mac dinh va khong co remoteUrl trong config: ve ban nhung
      loadJson('data/channels.json', function (err, d) {
        var n = err ? null : ST.nav.normalizeChannels(d);
        if (!n) { restoreCache(); revert('Không nạp được bản nhúng'); return; }
        swapList(n, 'nhung', 'Nguồn "' + src.name + '"'); renderMenu();
      });
      return;
    }
    fetchRemote(function (err, n) {
      if (err) { restoreCache(); ST.diag.log('Lỗi nguồn', src.name + ' | ' + err.message); revert('Không nạp được "' + src.name + '", giữ nguồn cũ (' + err.message + ')'); return; }
      swapList(n, 'link', 'Nguồn "' + src.name + '"'); renderMenu();
    });
  }
  function sourceAction() {
    var u = sourcesUrl(); toast('Đang đọc danh sách nguồn…');
    loadJson(u, function (err, d) {
      var list = err ? null : ST.nav.parseSources(d);
      if (!list) { ST.diag.log('Lỗi nguồn', 'sources.json: ' + (err ? err.message : 'không hợp lệ')); toast('Không đọc được danh sách nguồn (' + (err ? err.message : 'file không hợp lệ') + ')'); return; }
      useSource(ST.nav.nextSource(list, ls('stivi_remote') || ''));
    });
  }

  /* ---------- phat ---------- */
  var RETRY_MAX = 3;
  /* D1: nho bo phat da phat duoc kenh nay (HTML5 / AVPlay) de lan sau thu bo do truoc, khong phai doi qua loi. */
  function rememberEngine(ch, inf) {
    if (!inf || !inf.engine || S.engine !== 'auto') return;
    if (S.eng[ch.url] === inf.engine) return;
    if (inf.engine === 'avplay' && !S.eng[ch.url]) return;           // bo mac dinh phat duoc thi khong can ghi
    if (Object.keys(S.eng).length > 400) S.eng = {};
    S.eng[ch.url] = inf.engine; ls('stivi_eng', JSON.stringify(S.eng)); P.setPrefs(S.eng);
    ST.diag.log('Bộ phát', ch.name + ' chỉ phát được bằng ' + inf.engine);
  }
  /* Kenh trung ten o nhom khac ("TH Lâm Đồng 1" = "Lâm Đồng 1") -> gop link cua nhau lam du phong. */
  function twinKey(n) { var k = String(n || '').toLowerCase().replace(/^th\s+/, '').replace(/\s+hd$/, '').trim(); k = k.replace(/^hanoitv\s*/, 'hà nội ').replace(/^danangtv\s*/, 'đà nẵng ').replace(/^thừa thiên huế$/, 'huế'); return k === 'an ninh tv' ? 'antv' : k; }
  function withTwins(ch) {
    var k = twinKey(ch.name), seen = {}, bk = [], o = {}, p;
    seen[ch.url] = 1;
    function add(u) { if (u && !seen[u]) { seen[u] = 1; bk.push(u); } }
    (ch.backups || []).forEach(add);
    S.channels.forEach(function (c) { if (c !== ch && !c.drm && twinKey(c.name) === k) { add(c.url); (c.backups || []).forEach(add); } });
    for (p in ch) o[p] = ch[p];
    o.backups = bk; return o;
  }
  function playIdx(i, isRetry) {
    var ch = S.channels[i]; if (!ch) return;
    if (!isRetry) { S.retry = 0; S.started = false; }
    S.errShown = false;
    if (S.idx >= 0 && S.idx !== i) S.prev = S.idx;
    clearTimeout(skipT);
    S.idx = i; ls('stivi_last', ch.url); say(''); spin(true, 'Đang tải ' + ch.name + '…'); flashLabel(ch);
    P.play(withTwins(ch), {
      onBuffering: function (b) { if (b) spin(true, 'Đang tải ' + ch.name + '…'); else spin(false); },
      onPlaying: function (inf) { S.started = true; S.lastOk = Date.now(); ST.diag.removeLoai(ch.name); hideSplash(); rememberEngine(ch, inf); spin(false); say(''); S.errShown = false; S.skipRun = 0; S.retry = 0; if (S.fails[ch.url]) { delete S.fails[ch.url]; saveFails(); } },   // nhan SD/HD/FHD tu cap nhat khi thanh dang hien (info.js)
      onError: function (e) {
        var wait = S.started ? ST.nav.retryDelay(S.retry + 1, RETRY_MAX) : 0;   // chi thu lai khi dang xem ma bi dut; chua tung len hinh thi da thu het du phong -> bao loi ngay
        if (wait > 0) {
          S.retry++; say('');
          spin(true, 'Đang kết nối lại (lần ' + S.retry + '/' + RETRY_MAX + ')…');
          skipT = setTimeout(function () { if (S.idx === i && S.want < 0) playIdx(i, true); }, wait);
          return;
        }
        hideSplash(); spin(false); S.fails[ch.url] = (S.fails[ch.url] || 0) + 1; saveFails();
        ST.diag.log('Lỗi phát', ch.name + ' | ' + (e.detail || e.code));
        if (!S.started && S.lastOk && Date.now() - S.lastOk < 900000 && ST.diag.lyDo(ch.name).indexOf('sáp nhập') >= 0) ST.diag.bo(ch.name);
        // chi dua vao dien loai khi mang van tot (vua co kenh khac phat duoc trong 15 phut), tranh loai oan luc rot mang
        if (!S.started && S.lastOk && Date.now() - S.lastOk < 900000 && !(W.navigator && W.navigator.onLine === false)) ST.diag.addLoai(ch.name, ST.diag.lyDo(ch.name).indexOf('sáp nhập') >= 0 ? '' : 'kiểm tra lại nguồn');
        var nx = S.skipOn ? ST.nav.skipTarget(i, S.dir, S.channels.length, S.skipRun, SKIP_MAX) : -1;
        var inf = ST.nav.errorInfo(e.detail || e.code, W.navigator ? W.navigator.onLine : true);
        S.errShown = true;
        say('<b>' + inf.title + '</b><br><span>' + ch.name + '</span><br><small>' + inf.hint + '</small><br><small>' +
          (nx >= 0 ? 'Tự chuyển sang kênh kế tiếp…' : 'Bấm <b>OK</b> để thử lại · Lên/Xuống đổi kênh') + '</small><br><small class="dt">' + (e.detail || e.code) + '</small>');
        if (nx >= 0) { S.skipRun++; skipT = setTimeout(function () { if (S.idx === i && S.want < 0) playIdx(nx); }, 1500); }
      }
    });
  }

  /* ---------- doi kenh: nhan hien ngay, chi phat khi ngung bam 300ms (bam nhanh nhieu lan khong lam treo) ---------- */
  var playLater = ST.nav.debounce(function () { if (S.want >= 0) { var i = S.want; S.want = -1; playIdx(i); } }, 300);
  function switchBy(d) {
    if (!S.channels.length) return;
    S.dir = d < 0 ? -1 : 1;
    var base = S.want >= 0 ? S.want : S.idx;
    S.want = ST.nav.wrap(base, d, S.channels.length);
    say(''); flashLabel(S.channels[S.want]);
    playLater();
  }

  function recall() {
    if (S.prev < 0 || S.prev === S.idx) { toast('Chưa có kênh trước đó'); return; }
    playLater.cancel(); S.want = -1; playIdx(S.prev);
  }

  /* ---------- nhap so chuyen kenh (C3): gom phim, cho 2 giay, bao neu khong co kenh ---------- */
  function findByNumber(num) { for (var i = 0; i < S.channels.length; i++) if (S.channels[i].n === num) return i; return -1; }
  var numpad = ST.nav.numpad({
    wait: 2000, max: 4,
    onChange: function (b) { var nb = $('numBox'); nb.textContent = b; show('numBox', !!b); },
    onCommit: function (num) {
      var i = findByNumber(num);
      if (i < 0) { toast('Không có kênh ' + num); return; }
      playLater.cancel(); S.want = -1; playIdx(i);
    }
  });

  /* ---------- danh sach kenh (C4, C5) ---------- */
  var listPad = ST.nav.numpad({
    wait: 2000, max: 4,
    onChange: function (b) { var nb = $('numBox'); nb.textContent = b; show('numBox', !!b); },
    onCommit: function (num) { if (!ST.list.jumpToNumber(num)) toast('Không có kênh ' + num + (S.grp >= 0 ? ' trong nhóm này' : '')); }
  });
  function groupLabel() { return S.grp < 0 ? 'Tất cả' : S.allGroups[S.grp].label; }
  function viewOf() {
    var g = S.grp < 0 ? null : S.allGroups[S.grp];
    var v = g && g.key === FAVG.key ? ST.nav.filterView(S.channels, isFav) : ST.nav.groupView(S.channels, g ? g.key : '');
    S.viewIdx = v.idx; return v.list;
  }
  function playingGlobal() { return S.want >= 0 ? S.want : Math.max(0, S.idx); }
  function openList() {
    if (!S.channels.length) return;
    ST.info.hide(); numpad.cancel();
    var gi = playingGlobal();
    S.grp = -1; S.search = null;                         // moi lan mo: bat dau o "Tat ca", khong tim kiem
    var list = viewOf();
    ST.list.open(list, ST.nav.posIn(S.viewIdx, gi), ST.nav.posIn(S.viewIdx, S.idx), {
      onPick: function (i) { var g2 = S.viewIdx[i]; playLater.cancel(); S.want = -1; playIdx(g2); },
      onClose: function () { listPad.cancel(); S.search = null; },
      mark: mark,
      onMode: openModeFromList,
      onSort: openSort
    }, groupLabel() + ' (' + list.length + ')');
  }
  function openModeFromList() { ST.list.close(); openMenu(true); }
  function listButtonAction() { if (ST.list.buttonIndex() === 2) openSort(); else openModeFromList(); }

  /* ---------- sap xep kenh: popup chon kenh + doi cho, LUU thi danh sach ben trai theo thu tu moi va danh so lai ---------- */
  function openSort() {
    if (!S.channels.length) return;
    if (S.search !== null) stopSearch();                  // dang tim kenh: ve danh sach day du truoc
    playLater.cancel(); S.want = -1;
    ST.list.freeze(true);                                // danh sach ben trai khong tu an trong luc sap xep
    ST.sort.open(S.channels, { defPos: S.defPos, cursor: Math.max(0, S.idx), onSave: saveOrder, onClose: function () { ST.list.freeze(false); } });
  }
  function saveOrder(arr) {
    var curK = S.channels[S.idx] ? S.channels[S.idx]._k : null, prevK = S.channels[S.prev] ? S.channels[S.prev]._k : null, i;
    var keys = arr.map(function (c) { return c._k; }), isDef = keys.length === S.defKeys.length;
    for (i = 0; isDef && i < keys.length; i++) if (keys[i] !== S.defKeys[i]) isDef = false;
    try { if (isDef) W.localStorage.removeItem('stivi_order'); else W.localStorage.setItem('stivi_order', JSON.stringify(keys)); } catch (e) { }
    S.channels = arr.map(function (c, j) { var o = {}, p; for (p in c) o[p] = c[p]; o.n = j + 1; return o; });
    S.idx = -1; S.prev = -1;
    for (i = 0; i < S.channels.length; i++) { if (S.channels[i]._k === curK) S.idx = i; if (S.channels[i]._k === prevK) S.prev = i; }
    var list = viewOf();
    ST.list.setList(list, Math.max(0, ST.nav.posIn(S.viewIdx, S.idx)), ST.nav.posIn(S.viewIdx, S.idx), groupLabel() + ' (' + list.length + ')');
    ST.list.focusButton(2);
    toast(isDef ? 'Đã về thứ tự kênh mặc định' : 'Đã lưu thứ tự kênh – số kênh được đánh lại');
  }
  function changeGroup(d) {
    if (S.allGroups.length < 2) { toast('Chỉ có một nhóm kênh'); return; }
    S.grp = ST.nav.cycleGroup(S.grp, d, S.allGroups.length);
    var list = viewOf(), p = ST.nav.posIn(S.viewIdx, playingGlobal());
    var pl = ST.nav.posIn(S.viewIdx, S.idx);
    ST.list.setList(list, p < 0 ? 0 : p, pl, groupLabel() + ' (' + list.length + ')');
    if (!list.length) toast('Chưa có kênh yêu thích – bấm phím Vàng trong danh sách để thêm');
  }
  function toggleFavCurrent() {
    var ch = S.channels[S.idx]; if (!ch) return;
    var added = ST.nav.toggleKey(S.fav, ch.url); saveFav();
    toast(added ? '★ Đã thêm ' + ch.name + ' vào Yêu thích' : 'Đã bỏ ' + ch.name + ' khỏi Yêu thích');
  }

  /* ---------- tim kenh theo ten: bam so kieu T9 (2=ABC, 3=DEF ... 9=WXYZ), loc ngay khi bam ---------- */
  function searchLabel() { var q = S.search, sp = ''; for (var i = 0; i < q.length; i++) sp += (i ? ' ' : '') + q.charAt(i); return 'Tìm: ' + (sp || '…'); }
  function refreshSearch() {
    var v = ST.nav.searchView(S.channels, S.search); S.viewIdx = v.idx;
    ST.list.setList(v.list, 0, ST.nav.posIn(v.idx, S.idx), searchLabel() + ' (' + v.list.length + ')');
    if (!v.list.length) toast('Không có kênh khớp');
  }
  function startSearch() { listPad.cancel(); S.grp = -1; S.search = ''; refreshSearch(); }
  function stopSearch() { S.search = null; S.grp = -1; var list = viewOf(); ST.list.setList(list, Math.max(0, ST.nav.posIn(S.viewIdx, playingGlobal())), ST.nav.posIn(S.viewIdx, S.idx), groupLabel() + ' (' + list.length + ')'); }
  function searchKey(k) {
    var L = ST.list;
    if (L.onButton() && (k === KEY.LEFT || k === KEY.RIGHT)) L.focusButton(k === KEY.RIGHT ? 2 : 1);
    else if (k === KEY.UP) L.move(-1);
    else if (k === KEY.DOWN) L.move(1);
    else if (k === KEY.CHDOWN) L.page(-1);
    else if (k === KEY.CHUP) L.page(1);
    else if (k === KEY.ENTER) okList.down();
    else if (k === KEY.RED) stopSearch();
    else if (k === KEY.LEFT || k === KEY.BACK || k === KEY.ESC) { if (S.search) { S.search = S.search.slice(0, -1); refreshSearch(); } else stopSearch(); }   // Trai/Back: xoa 1 so; het so thi thoat tim kiem
    else if ((k >= 48 && k <= 57) || (k >= 96 && k <= 105)) { S.search += String(k >= 96 ? k - 96 : k - 48); refreshSearch(); }
    else return false;
    return true;
  }
  function toggleFav() {
    var ch = ST.list.current(); if (!ch) return;
    var added = ST.nav.toggleKey(S.fav, ch.url); saveFav();
    toast(added ? 'Đã thêm vào Yêu thích' : 'Đã bỏ khỏi Yêu thích');
    if (!added && S.grp >= 0 && S.allGroups[S.grp].key === FAVG.key) {       // dang o nhom Yeu thich: kenh bien mat khoi danh sach
      var c = ST.list.cursor(), list = viewOf();
      ST.list.setList(list, Math.min(c, list.length - 1), ST.nav.posIn(S.viewIdx, S.idx), groupLabel() + ' (' + list.length + ')');
    } else ST.list.refresh();
  }
  var okList = ST.nav.longPress({ ms: 700, onShort: function () { if (!ST.list.isOpen()) return; if (ST.list.onButton()) listButtonAction(); else ST.list.pick(); }, onLong: function () { if (!ST.list.isOpen()) return; if (ST.list.onButton()) listButtonAction(); else toggleFav(); } });
  function listKey(k) {
    var L = ST.list;
    if (k === KEY.UP) L.move(-1);
    else if (k === KEY.DOWN) L.move(1);
    else if (k === KEY.RED) startSearch();
    else if (k === KEY.RIGHT) { if (L.onButton()) L.focusButton(2); else changeGroup(1); }   // Trai/Phai doi nhom (bang phim muc 8); dang o hang nut: sang nut Sap xep kenh
    else if (k === KEY.GREEN) changeGroup(-1);
    else if (k === KEY.YELLOW) toggleFav();
    else if (k === KEY.CHDOWN) L.page(-1);
    else if (k === KEY.CHUP) L.page(1);
    else if (k === KEY.ENTER) { if (listPad.active()) listPad.commit(); else okList.down(); }   // OK ngan: chon kenh; giu OK: them/bo yeu thich
    else if (k === KEY.LEFT) { if (listPad.active()) listPad.cancel(); else L.focusButton(1); }   // Trai lan nua: len nut Doi che do (dang o nut Sap xep thi ve nut Doi che do) (nhom truoc: phim Xanh la)
    else if (k === KEY.BACK || k === KEY.ESC) { if (listPad.active()) listPad.cancel(); else L.close(); }
    else if ((k >= 48 && k <= 57) || (k >= 96 && k <= 105)) { listPad.digit(k >= 96 ? k - 96 : k - 48); L.touch(); }
    else return false;
    return true;
  }

  /* ---------- menu che do: giu OK 0,7 giay (C11) ---------- */
  var ASPECTS = [['auto', 'Tự động'], ['stretch', 'Kéo giãn 16:9'], ['crop', 'Lấp đầy (cắt)']];
  var QUALS = [['auto', 'Tự động'], ['high', 'Cao nhất'], ['low', 'Thấp nhất']];
  var ENGINES = [['auto', 'Tự động'], ['avplay', 'Chỉ AVPlay'], ['video', 'Chỉ HTML5']];
  var SLEEPS = [0, 30, 60, 90, 120];
  function labelOf(tbl, k) { for (var i = 0; i < tbl.length; i++) if (tbl[i][0] === k) return tbl[i][1]; return ''; }
  function keysOf(tbl) { var r = []; for (var i = 0; i < tbl.length; i++) r.push(tbl[i][0]); return r; }
  var sleepT = 0, sleepWarnT = 0;
  function setSleep(min) {
    clearTimeout(sleepT); clearTimeout(sleepWarnT); S.sleepMin = min; S.sleepAt = 0;
    if (!min) return;
    S.sleepAt = Date.now() + min * 60000;
    sleepWarnT = setTimeout(function () { toast('TV sẽ tắt sau 1 phút'); }, Math.max(0, min * 60000 - 60000));
    sleepT = setTimeout(function () { P.stop(); exitApp(); }, min * 60000);
  }
  function sleepLeft() { return S.sleepAt ? Math.max(1, Math.round((S.sleepAt - Date.now()) / 60000)) : 0; }
  function reloadList() {
    toast('Đang tải lại danh sách…');
    loadJson('data/epg.json', function (e2, d2) { if (!e2 && ST.epg) ST.epg.setData(d2); });
    if (remoteUrl()) {
      fetchRemote(function (err, n) {
        if (!err) { swapList(n, 'link', 'Đã tải lại từ link'); return; }
        ST.diag.log('Lỗi danh sách', err.message);
        toast('Không tải được từ link, giữ danh sách hiện tại (' + err.message + ')');   // loi mang: khong mat danh sach dang dung
      });
      return;
    }
    loadJson('data/channels.json', function (err, d) {
      var n = err ? null : ST.nav.normalizeChannels(d);
      if (!n) { toast('Không tải lại được: ' + (err ? err.message : 'file hỏng')); return; }
      swapList(n, 'nhung', 'Đã tải lại');
    });
  }

  /* Muc menu: 3 che do, roi cac muc cai dat (B15). confirm = xoa can bam OK 2 lan. */
  function menuItems() {
    var nf = Object.keys(S.fails).length, nv = Object.keys(S.fav).length, it = [];
    MODES.forEach(function (m) { it.push({ kind: 'mode', id: m[0], text: m[1] }); });
    it.push({ kind: 'act', id: 'reload', text: 'Tải lại danh sách kênh', val: S.source === 'link' ? 'từ link' : 'bản nhúng' });
    if (sourcesUrl()) it.push({ kind: 'act', id: 'source', text: 'Nguồn danh sách kênh', val: curSourceName() });
    it.push({ kind: 'act', id: 'quality', text: 'Chất lượng ưu tiên', val: labelOf(QUALS, S.quality) });
    it.push({ kind: 'act', id: 'engine', text: 'Bộ phát video', val: labelOf(ENGINES, S.engine) });
    it.push({ kind: 'act', id: 'aspect', text: 'Tỷ lệ hình', val: labelOf(ASPECTS, S.aspect) });
    it.push({ kind: 'act', id: 'logo', text: 'Logo kênh trong danh sách', val: S.logo ? 'BẬT' : 'TẮT' });
    it.push({ kind: 'act', id: 'sleep', text: 'Hẹn giờ tắt', val: S.sleepAt ? 'còn ' + sleepLeft() + ' phút' : 'Tắt' });
    it.push({ kind: 'act', id: 'start', text: 'Khi mở app', val: S.startList ? 'Mở danh sách' : 'Phát kênh cuối' });
    it.push({ kind: 'act', id: 'skip', text: 'Tự bỏ qua kênh lỗi', val: S.skipOn ? 'BẬT' : 'TẮT' });
    it.push({ kind: 'act', id: 'diag', text: 'Thông tin máy / nhật ký lỗi', val: '' });
    it.push({ kind: 'act', id: 'clearFail', text: S.confirm === 'clearFail' ? 'Bấm OK lần nữa để xóa dấu lỗi' : 'Xóa dấu lỗi ⚠', val: nf ? '(' + nf + ')' : '' });
    if (updateUrl()) { var uu = savedUpdate(); it.push({ kind: 'act', id: 'update', text: uu ? 'Có bản mới ' + uu.version : 'Kiểm tra bản mới', val: 'đang dùng ' + APP_VERSION }); }
    it.push({ kind: 'act', id: 'clearFav', text: S.confirm === 'clearFav' ? 'Bấm OK lần nữa để xóa yêu thích' : 'Xóa danh sách yêu thích ★', val: nv ? '(' + nv + ')' : '' });
    return it;
  }
  function renderMenu() {
    var box = $('menu'); box.innerHTML = '';
    var top = D.createElement('div'); top.className = 'mtop'; box.appendChild(top);       // 2 nut tren cung nam giua, phia tren luoi 2 cot
    var grid = D.createElement('div'); grid.className = 'mgrid'; box.appendChild(grid);
    menuItems().forEach(function (m, i) {
      var d = D.createElement('div');
      d.className = 'item' + (i === S.menuSel ? ' sel' : '') + (m.kind === 'act' ? ' act' : '');
      d.innerHTML = m.text + (m.id === 'stivi' ? '<span class="ck">✓</span>' : (m.val ? '<span class="ck">' + m.val + '</span>' : ''));
      d.onclick = function () { S.menuSel = i; S.confirm = ''; chooseMode(); };
      (i < 2 ? top : grid).appendChild(d);
    });
  }
  /* Luoi menu: muc 0,1 la hang tren cung (giua); tu muc 2 tro di xep 2 cot. moveMenu(dRow, dCol): Len/Xuong doi hang (cung cot, di vong), Trai/Phai doi cot. */
  function menuPos(i) { return i < 2 ? { r: 0, c: i } : { r: 1 + Math.floor((i - 2) / 2), c: (i - 2) % 2 }; }
  function menuAt(r, c, n) {                                  // muc o (hang, cot); cot thieu (hang cuoi le) thi lay muc cuoi cua hang do
    var i = r === 0 ? c : 2 + (r - 1) * 2 + c;
    if (i >= n) i = n - 1;
    return i;
  }
  function moveMenu(dr, dc) {
    var n = menuItems().length, p = menuPos(S.menuSel), rows = menuPos(n - 1).r + 1, i;
    if (dr) { var r = (p.r + dr + rows) % rows; i = menuAt(r, p.c, n); }
    else { var c = p.c + dc; if (c < 0 || c > 1) return; i = menuAt(p.r, c, n); if (menuPos(i).c !== c) return; }
    S.menuSel = i; S.confirm = ''; renderMenu();
  }
  function openMenu(on) { S.menuOpen = on; S.confirm = ''; show('modeMenu', on); if (on) { S.menuSel = 3; renderMenu(); } }
  function chooseMode() {
    var m = menuItems()[S.menuSel];
    if (m.kind === 'act') {
      if (m.id === 'reload') { openMenu(false); reloadList(); return; }
      if (m.id === 'source') { sourceAction(); return; }
      if (m.id === 'diag') { openMenu(false); openDiag(true); return; }
      if (m.id === 'update') { updateAction(); return; }
      if (m.id === 'quality') { S.quality = ST.nav.cycle(keysOf(QUALS), S.quality); ls('stivi_quality', S.quality); P.setOptions({ quality: S.quality }); toast('Chất lượng áp dụng từ kênh kế tiếp'); renderMenu(); return; }
      if (m.id === 'engine') { S.engine = ST.nav.cycle(keysOf(ENGINES), S.engine); ls('stivi_engine', S.engine); P.setOptions({ engine: S.engine }); toast('Bộ phát áp dụng từ lần phát kế tiếp'); renderMenu(); return; }
      if (m.id === 'aspect') { S.aspect = ST.nav.cycle(keysOf(ASPECTS), S.aspect); ls('stivi_aspect', S.aspect); P.setOptions({ aspect: S.aspect }); renderMenu(); return; }
      if (m.id === 'logo') { S.logo = !S.logo; ls('stivi_logo', S.logo ? '1' : '0'); ST.list.setLogos(S.logo); renderMenu(); return; }
      if (m.id === 'sleep') { var cur = S.sleepAt ? S.sleepMin : 0; setSleep(ST.nav.cycle(SLEEPS, cur)); renderMenu(); return; }
      if (m.id === 'start') { S.startList = !S.startList; ls('stivi_start', S.startList ? 'list' : 'last'); renderMenu(); return; }
      if (m.id === 'skip') { S.skipOn = !S.skipOn; ls('stivi_skip', S.skipOn ? '1' : '0'); S.skipRun = 0; }
      else if (S.confirm !== m.id) { S.confirm = m.id; }              // xoa: bam OK lan 1 chi hoi lai
      else {
        if (m.id === 'clearFail') { S.fails = {}; saveFails(); toast('Đã xóa dấu lỗi'); }
        else { S.fav = {}; saveFav(); toast('Đã xóa danh sách yêu thích'); }
        S.confirm = '';
      }
      renderMenu(); return;
    }
    if (m.id === 'stivi') { openMenu(false); return; }
    ls('app_mode', m.id); toast('Đang chuyển sang chế độ ' + m.text + '…');
    P.stop();
    if (W.AndroidHost && W.AndroidHost.switchMode) { try { W.AndroidHost.switchMode(m.id); return; } catch (e) { } }   // app Android: doi man hinh that
    setTimeout(function () { W.location.href = '../index.html'; }, 250);   // app vo doc app_mode roi vao dung giao dien
  }

  var okPress = ST.nav.longPress({
    ms: 700,
    onLong: function () { numpad.cancel(); ST.info.hide(); openMenu(true); },
    onShort: function () { if (S.errShown && S.idx >= 0) playIdx(S.idx); else if (ST.info.visible()) openList(); else if (S.idx >= 0) flashLabel(S.channels[S.idx]); }   // OK: hien thanh thong tin; OK lan nua: mo danh sach
  });

  var exitT = 0;
  /* Bang hoi thoat to, nen do: Trai/Phai chon, OK xac nhan, Back = o lai. Mac dinh chon "O LAI" de bam nham khong thoat. */
  function renderExitAsk() {
    $('exStay').className = 'btn' + (S.exitSel === 0 ? ' sel' : '');
    $('exQuit').className = 'btn' + (S.exitSel === 1 ? ' sel' : '');
    $('exRefresh').className = 'btn wide' + (S.exitSel === 2 ? ' sel' : '');
  }
  function openExitAsk(on) {
    S.exitAsk = on; S.exitSel = 0; show('exitAsk', on);
    if (on) renderExitAsk();
  }
  function exitApp() { try { W.tizen.application.getCurrentApplication().exit(); } catch (e) { try { W.close(); } catch (e2) { } } }

  function registerKeys() {
    var names = ['0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'ColorF0Red', 'ColorF1Green', 'ColorF2Yellow', 'ColorF3Blue',
      'MediaPlay', 'MediaPause', 'MediaPlayPause', 'MediaStop', 'MediaFastForward', 'MediaRewind', 'ChannelUp', 'ChannelDown', 'Info'];
    names.forEach(function (n) { try { W.tizen.tvinputdevice.registerKey(n); } catch (e) { } });
  }

  var sortEnter = false;
  D.addEventListener('keydown', function (e) {
    var k = e.keyCode;
    if (k === 457) { S.diagOff = 0; openDiag(!S.diagOpen); e.preventDefault(); return; }      // phim INFO: mo / dong nhat ky o bat ky man nao (de chup hinh)
    if (k === KEY.ENTER && (okPress.fired() || okList.fired())) { e.preventDefault(); return; }       // dang giu OK sau khi menu da mo: bo qua phim lap
    if (S.exitAsk) {                                                       // bang hoi thoat: nhan het phim
      if (k === KEY.LEFT) { S.exitSel = 0; renderExitAsk(); }
      else if (k === KEY.RIGHT) { S.exitSel = 1; renderExitAsk(); }
      else if (k === KEY.DOWN) { S.exitSel = 2; renderExitAsk(); }
      else if (k === KEY.UP) { if (S.exitSel === 2) S.exitSel = 0; renderExitAsk(); }
      else if (k === KEY.ENTER) {
        if (S.exitSel === 1) { openExitAsk(false); P.stop(); exitApp(); }
        else if (S.exitSel === 2) { openExitAsk(false); toast('Đang làm mới…'); setTimeout(function () { W.location.reload(); }, 250); }   // F5: tai lai STIVI tu dau (nho kenh cuoi)
        else openExitAsk(false);
      }
      else if (k === KEY.BACK || k === KEY.ESC) openExitAsk(false);
      e.preventDefault(); return;
    }
    if (S.diagOpen) {                                                      // E2: man thong tin may - Do xoa nhat ky, OK/Back/Xanh duong dong
      if (k === KEY.RED) { ST.diag.clear(); S.diagOff = 0; renderDiag(); }
      else if (k === KEY.UP) { S.diagOff = Math.max(0, (S.diagOff || 0) - 8); renderDiag(); }
      else if (k === KEY.DOWN) { S.diagOff = (S.diagOff || 0) + 8; renderDiag(); }
      else if (k === KEY.ENTER || k === KEY.BACK || k === KEY.ESC || k === KEY.BLUE) openDiag(false);
      e.preventDefault(); return;
    }
    if (ST.sort.isOpen()) {                                                // popup Sap xep kenh: nhan het phim (OK giu lap thi bo qua)
      if (k === KEY.ENTER) { if (sortEnter) { e.preventDefault(); return; } sortEnter = true; }
      ST.sort.key(k); e.preventDefault(); return;
    }
    if (ST.list.isOpen()) { if (!(S.search !== null ? searchKey(k) : listKey(k))) return; }
    else if (S.menuOpen) {
      if (k === KEY.UP) moveMenu(-1, 0);
      else if (k === KEY.DOWN) moveMenu(1, 0);
      else if (k === KEY.LEFT) moveMenu(0, -1);
      else if (k === KEY.RIGHT) moveMenu(0, 1);
      else if (k === KEY.ENTER) chooseMode();
      else if (k === KEY.BACK || k === KEY.ESC || k === KEY.BLUE) openMenu(false);
      else return;
    } else if ((k >= 48 && k <= 57) || (k >= 96 && k <= 105)) numpad.digit(k >= 96 ? k - 96 : k - 48);
    else if (numpad.active() && k === KEY.ENTER) numpad.commit();           // OK khi dang go so: chuyen ngay
    else if (numpad.active() && (k === KEY.BACK || k === KEY.ESC)) numpad.cancel();   // Back khi dang go so: huy, khong thoat app
    else if (k === KEY.RED) toggleFavCurrent();                             // Do: them/bo yeu thich kenh dang xem
    else if (k === KEY.GREEN) { openList(); changeGroup(1); }                // Xanh la: doi nhom (mo danh sach o nhom ke tiep)
    else if (k === KEY.YELLOW) recall();                                    // Vang: ve kenh truoc do (tam, cho den khi co man lich phat song)
    else if (k === KEY.BLUE) openMenu(true);                                // Xanh duong: cai dat (menu)
    else if (k === KEY.RIGHT) flashLabel(S.channels[S.idx >= 0 ? S.idx : 0]);   // Phai: hien thong tin chuong trinh
    else if (k === KEY.LEFT) openList();                                    // Trai: mo danh sach kenh
    else if (k === KEY.ENTER) okPress.down();                              // OK ngan: xu ly khi nha phim; giu 0,7 giay: menu che do
    else if (k === KEY.UP || k === KEY.CHDOWN) switchBy(-1);       // Len / CH- : kenh truoc
    else if (k === KEY.DOWN || k === KEY.CHUP) switchBy(1);        // Xuong / CH+ : kenh sau (theo bang phim o muc 8 cua dac ta: Len = truoc, Xuong = sau)
    else if (k === KEY.BACK || k === KEY.ESC) {                              // Back: dong lop dang mo; o man xem bam 2 lan moi thoat
      if (W.AndroidHost && W.AndroidHost.confirmExit) { try { W.AndroidHost.confirmExit(); } catch (e) { openExitAsk(true); } } else openExitAsk(true);   // app Android: hop thoat chung 6 nut (native); Tizen: bang HTML
    }
    else return;
    e.preventDefault();
  }, false);

  D.addEventListener('keyup', function (e) {
    if (e.keyCode !== KEY.ENTER) return;
    sortEnter = false;
    if (okPress.held()) okPress.up(); else if (okList.held()) okList.up();
  }, false);

  /* Mang rot roi co lai: kenh dang bao loi thi phat lai ngay, khong doi nguoi dung bam. */
  W.addEventListener('offline', function () { toast('Mất kết nối mạng'); }, false);
  W.addEventListener('online', function () {
    if (S.idx >= 0 && P.state() === 'error') { toast('Đã có mạng trở lại'); playIdx(S.idx); }
  }, false);

  /* App bi day xuong nen (bam Home, mo app khac): AVPlay phai dung va giai phong; quay lai thi phat lai kenh dang xem. */
  var hiddenIdx = -1;
  D.addEventListener('visibilitychange', function () {
    if (D.hidden) { if (S.idx >= 0 && P.state() !== 'idle') { hiddenIdx = S.idx; clearTimeout(skipT); P.stop(); spin(false); } }
    else if (hiddenIdx >= 0) { var i = hiddenIdx; hiddenIdx = -1; playIdx(i); }
  }, false);

  /* Theo doi "giat": neu vong lap bi treo > 0,7 giay thi ghi lai dang o man nao. */
  function startLagWatch() {
    var last = Date.now(), n = 0;
    setInterval(function () {
      var now = Date.now(), d = now - last - 250; last = now;
      if (d > 700 && n < 40) { n++; try { ST.diag.log('Giật', 'treo ' + d + 'ms · ' + (ST.list.isOpen() ? 'đang mở danh sách' : (S.menuOpen ? 'menu' : 'xem kênh')) + ' · phát ' + P.state()); } catch (e) { } }
    }, 250);
  }

  /* ---------- khoi dong ---------- */
  function start() {
    ls('app_mode', 'stivi');       // lan mo sau vao lai che do nay
    registerKeys();
    setTimeout(hideSplash, 8000);                // E3: phong khi kenh dau cham, khong de man khoi dong che mai
    S.aspect = ls('stivi_aspect') || 'auto'; S.quality = ls('stivi_quality') || 'auto';
    S.engine = ls('stivi_engine') || 'auto';
    try { S.eng = JSON.parse(ls('stivi_eng') || '{}') || {}; } catch (e3) { S.eng = {}; }
    if (ls('stivi_eng_v') !== '6') { S.eng = {}; ls('stivi_eng', '{}'); ls('stivi_eng_v', '6'); }   // ban 4/5 tung ghi nham bo phat video cho ca may
    P.setPrefs(S.eng);
    P.setOptions({ aspect: S.aspect, quality: S.quality, engine: S.engine });
    S.startList = ls('stivi_start') === 'list';
    S.logo = ls('stivi_logo') !== '0'; ST.list.setLogos(S.logo);       // logo kenh: mac dinh BAT (tai tre khi cuon cho nhe), tat trong menu neu thay giat
    startLagWatch();
    P.init($('screen'));
    spin(true, 'Đang nạp danh sách kênh…');
    loadChannels(function (err) {
      if (err) { hideSplash(); spin(false); say('Chưa có danh sách kênh.<br><small>' + err.message + '</small>'); return; }
      var li = ST.nav.findByUrl(S.channels, ls('stivi_last'));
      loadJson('data/epg.json', function (e2, d2) { if (!e2 && ST.epg) ST.epg.setData(d2); });   // lich la tuy chon: thieu file van chay binh thuong
      playIdx(li >= 0 ? li : 0);               // mo lai dung kenh xem lan truoc
      if (S.startList) openList();             // cai dat 'Khi mo app': ve danh sach
      backgroundUpdateCheck();                 // D7: bao co ban moi
      backgroundRefresh();                     // D6: link danh sach da qua 6 gio -> cap nhat ngam
    });
  }
  ST.app = { state: S, playIdx: playIdx, switchBy: switchBy, toast: toast };
  if (D.readyState === 'loading') D.addEventListener('DOMContentLoaded', start); else start();
})(window);
