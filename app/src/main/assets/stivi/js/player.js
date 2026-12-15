/* STivi - lop Player: mot giao dien chung, hai bo phat phia sau (AVPlay cua Samsung, the <video> HTML5).
 *   ST.player.init(containerEl)
 *   ST.player.play(channel, {onPlaying(info), onBuffering(bool), onError(err)})   // channel = {url, backups[], ua, referer, name}
 *   ST.player.stop(), pause(), resume(), height()
 * Thu tu: AVPlay -> <video>; moi bo thu link chinh roi link du phong. Het cach thi bao onError({code, detail, tried}).
 * Moi lan play() co "ma phien" (gen): ket qua tre cua kenh truoc bi bo qua, doi kenh nhanh khong bi lech.
 * Chi dung cu phap ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};
  var D = W.document;

  var BUILD = 'stivi-15';
  var DEFAULT_UA = 'VLC/3.0.18 LibVLC/3.0.18';
  var AV_FIRST_TIMEOUT = 7000;
  var START_TIMEOUT = 8000;       // sau chung nay chua co hinh -> that bai
  var STALL_MS = 12000;           // dang phat ma dung hinh chung nay -> that bai

  var opts = { aspect: 'auto', quality: 'auto', engine: 'auto' }, prefs = {};   // engine: auto | avplay | video ; prefs: url -> bo phat da phat duoc (D1)   // aspect: auto | stretch | crop ; quality: auto | high | low (C11)
  var AV_ASPECT = { auto: 'PLAYER_DISPLAY_MODE_LETTER_BOX', stretch: 'PLAYER_DISPLAY_MODE_FULL_SCREEN', crop: 'PLAYER_DISPLAY_MODE_CROPPED_FULL' };
  var VID_FIT = { auto: 'contain', stretch: 'fill', crop: 'cover' };
  var box, vid, av = null, gen = 0, timers = {}, cur = null, handlers = null, state = 'idle', lastH = 0;

  /* ---- vet thoi gian: moi lan chon kenh ghi 1 dong vao nhat ky (xem: phim INFO hoac menu giu OK > Thong tin may) ---- */
  var trace = [], t0 = 0, traceCh = null;
  function tr(msg) { trace.push(((Date.now() - t0) / 1000).toFixed(1) + 's ' + msg); }
  function trg(g, msg) { if (g === gen) tr(msg); }
  function flush(res) {
    if (!traceCh) return;
    var nm = traceCh.name; traceCh = null;
    try { if (ST.diag) ST.diag.log('Phát', nm + ' ' + res + ' · ' + trace.join(' › ')); } catch (e) { }
  }
  /* ---- bo nho link: kenh nay link nao da phat duoc (thu truoc) + ten mien nao vua loi (xep xuong cuoi, 20 phut) ---- */
  var MEMO_KEY = 'stivi_memo', BAD_TTL = 6 * 3600 * 1000, memo = { ok: {}, bad: {} };
  try { var mm = JSON.parse(W.localStorage.getItem(MEMO_KEY) || 'null'); if (mm && mm.ok && mm.bad) memo = mm; } catch (e) { }
  function saveMemo() {
    try {
      if (Object.keys(memo.ok).length > 300) memo.ok = {};
      W.localStorage.setItem(MEMO_KEY, JSON.stringify(memo));
    } catch (e) { }
  }
  function isBad(host) { var t = memo.bad[host]; return !!t && Date.now() - t < BAD_TTL; }
  /** Thu tu link: link da tung phat duoc len dau, link o ten mien vua loi xuong cuoi, con lai giu nguyen thu tu. */
  function orderUrls(ch) {
    var urls = [ch.url].concat(ch.backups || []), good = [], bad = [], i;
    for (i = 0; i < urls.length; i++) (isBad(hostOf(urls[i])) ? bad : good).push(urls[i]);
    var ok = memo.ok[ch.url];
    if (ok) { var k = good.indexOf(ok); if (k > 0) { good.splice(k, 1); good.unshift(ok); } }
    return good.concat(bad);
  }
  function hostOf(u) { var m = /^[a-z]+:\/\/([^\/:?#]+)/i.exec(u || ''); return m ? m[1].toLowerCase() : ''; }
  function hasAvplay() { try { return !!(W.webapis && W.webapis.avplay && W.webapis.avplay.open); } catch (e) { return false; } }
  function hasVideo() { return !!D.createElement('video').canPlayType; }
  function clearT() { for (var k in timers) { clearTimeout(timers[k]); clearInterval(timers[k]); } timers = {}; }

  function setPlane(on) {           // AVPlay ve o lop duoi trang web -> trang phai trong suot
    D.documentElement.style.background = on ? 'transparent' : '#000';
    D.body.style.background = on ? 'transparent' : '#000';
  }

  /** Thu tu bo phat (D1): ep chi dung 1 bo (neu co), khong thi bo da tung phat duoc kenh nay dung truoc, con lai theo mac dinh. */
  function engineOrder(avail, pref, forced) {
    var i;
    if (forced && forced !== 'auto') { for (i = 0; i < avail.length; i++) if (avail[i] === forced) return [forced]; return avail.slice(); }   // bo ep khong co tren may nay -> dung bo con lai
    var r = avail.slice();
    for (i = 1; i < r.length; i++) if (r[i] === pref) { r.splice(i, 1); r.unshift(pref); break; }
    return r;
  }

  function init(el) {
    box = el;
    vid = D.createElement('video');
    vid.setAttribute('playsinline', ''); vid.setAttribute('tabindex', '-1');
    vid.style.cssText = 'position:absolute;left:0;top:0;width:100%;height:100%;background:transparent;display:none';
    vid.setAttribute('poster', 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7');   // poster trong suot: WebView Android khong hien nut play tron mac dinh
    box.appendChild(vid);
  }

  function teardown() {
    clearT();
    if (vid) { vid.onplaying = vid.onerror = vid.onwaiting = vid.onloadedmetadata = null; try { vid.pause(); vid.removeAttribute('src'); vid.load(); } catch (e) { } vid.style.display = 'none'; }
    if (av) { try { av.stop(); } catch (e1) { } try { av.close(); } catch (e2) { } av = null; }
    setPlane(false);
  }

  /* ---------- bo phat AVPlay ---------- */
  function avEngine(url, ch, g, started, fail, buffering) {
    var a = W.webapis.avplay, ok = false, pos = 0, lastP = -1, lastMove = Date.now(), stalled = false;
    av = a;
    try { a.stop(); a.close(); } catch (e) { }
    setPlane(true);
    try {
      a.open(url); tr('open');
      try { a.setStreamingProperty('USER_AGENT', ch.ua || DEFAULT_UA); } catch (eu) { }   // may chu hay chan UA mac dinh cua TV: dung UA nhu luc kiem link (VLC)
      try { a.setBufferingParam('PLAYER_BUFFER_FOR_PLAY', 'PLAYER_BUFFER_SIZE_IN_SECOND', 2); a.setBufferingParam('PLAYER_BUFFER_FOR_RESUME', 'PLAYER_BUFFER_SIZE_IN_SECOND', 4); } catch (eb) { }
      try { a.setDisplayRect(0, 0, 1920, 1080); } catch (er) { }
      try { a.setDisplayMethod(AV_ASPECT[opts.aspect]); } catch (em) { }
      try { if (opts.quality !== 'auto') a.setStreamingProperty('ADAPTIVE_INFO', 'STARTBITRATE=' + (opts.quality === 'high' ? 'HIGHEST' : 'LOWEST')); } catch (eq) { }
      try { a.setSilentSubtitle(true); } catch (es) { }
      a.setListener({
        onbufferingstart: function () { if (g === gen) buffering(true); },
        onbufferingcomplete: function () { if (g === gen) buffering(false); },
        oncurrentplaytime: function (ms) {
          if (g !== gen) return;
          pos = ms;
          if (!ok && ms >= 0) { ok = true; started(); }
        },
        onstreamcompleted: function () { if (g === gen) fail('ended'); },
        onerror: function (e) { if (g === gen) fail('avplay ' + e); },
        onevent: function () { }
      });
      a.prepareAsync(function () {
        if (g !== gen) return;
        tr('prepared');
        try { a.play(); } catch (e) { fail('avplay play'); }
      }, function (e) { if (g === gen) fail('avplay prepare ' + e); });
    } catch (e2) { fail('avplay open ' + e2); return; }

    timers.stall = setInterval(function () {
      if (g !== gen) return;
      var gs = ''; try { gs = a.getState(); } catch (e) { }
      if (pos !== lastP || gs !== 'PLAYING') { lastP = pos; lastMove = Date.now(); }
      else if (ok && !stalled && Date.now() - lastMove > STALL_MS) { stalled = true; fail('stall'); }
    }, 1000);

    return {
      pause: function () { try { a.pause(); } catch (e) { } },
      resume: function () { try { a.play(); } catch (e) { } },
      height: function () {
        try {
          var infos = a.getCurrentStreamInfo() || [];
          for (var i = 0; i < infos.length; i++) {
            if (infos[i].type === 'VIDEO') { var j = JSON.parse(infos[i].extra_info); return +(j.Height || j.height) || 0; }
          }
        } catch (e) { }
        return 0;
      }
    };
  }

  /* ---------- bo phat the <video> ---------- */
  function vidEngine(url, ch, g, started, fail, buffering) {
    var ok = false, lastT = -1, lastMove = Date.now(), stalled = false;
    vid.style.display = 'block'; vid.style.objectFit = VID_FIT[opts.aspect];
    vid.preload = 'auto';
    var tPlay = 0;
    function seen() {       // chi tinh la "len hinh" khi that su co khung hinh; chi co tieng (videoWidth = 0 qua 3,5 giay) -> bo link nay, thu link ke tiep
      if (g !== gen || ok) return;
      if (vid.videoWidth > 0) { ok = true; started(); return; }
      if (Date.now() - tPlay > 3500) { fail('không có hình (chỉ có tiếng)'); return; }
      timers.nov = setTimeout(seen, 400);
    }
    vid.onplaying = function () { if (g !== gen) return; buffering(false); if (!ok) { if (!tPlay) tPlay = Date.now(); clearTimeout(timers.nov); seen(); } };
    vid.onwaiting = function () { if (g === gen && ok) buffering(true); };
    vid.onloadedmetadata = function () { trg(g, 'metadata'); };
    vid.onerror = function () { if (g === gen) fail('video error ' + (vid.error ? vid.error.code : '')); };
    vid.src = url;
    var pr = vid.play(); if (pr && pr.catch) pr.catch(function () { });
    timers.stall = setInterval(function () {
      if (g !== gen) return;
      var t = vid.currentTime;
      if (t !== lastT || vid.paused) { lastT = t; lastMove = Date.now(); }
      else if (ok && !stalled && Date.now() - lastMove > STALL_MS) { stalled = true; fail('stall'); }
    }, 1000);
    return {
      pause: function () { vid.pause(); },
      resume: function () { var p = vid.play(); if (p && p.catch) p.catch(function () { }); },
      height: function () { return vid.videoHeight || 0; }
    };
  }

  /** Hoi thu link bang XHR (chi doc dau tra loi, roi ngat) de bao ma HTTP that su. cb(chuoi mo ta). */
  function probe(url, cb) {
    var done = false;
    function fin(m) { if (done) return; done = true; try { x.abort(); } catch (e) { } cb(m); }
    var x = new XMLHttpRequest();
    try {
      x.open('GET', url, true); x.timeout = 3000;
      x.onreadystatechange = function () { if (x.readyState >= 2) fin('HTTP ' + x.status); };
      x.onerror = function () { fin('khong ket noi duoc (mang / chung chi / bi chan)'); };
      x.ontimeout = function () { fin('het gio cho'); };
      x.send();
    } catch (e) { fin('loi ' + (e && e.message)); }
  }

  /* ---------- play: thu lan luot (bo phat x link) ---------- */
  function play(ch, h) {
    gen++;
    var g = gen, tried = [], plan = [], i, urls = orderUrls(ch);
    teardown();
    trace = []; t0 = Date.now(); traceCh = ch; tr('bắt đầu');
    cur = ch; handlers = h || {}; state = 'loading'; lastH = 0;
    var engines = [];
    if (hasAvplay()) engines.push('avplay');
    if (hasVideo()) engines.push('video');
    engines = engineOrder(engines, prefs[ch.url], opts.engine);
    for (var e = 0; e < engines.length; e++) for (i = 0; i < urls.length; i++) plan.push({ url: urls[i], eng: engines[e], isBackup: urls[i] !== ch.url });   // bo phat 1 thu het cac link (ke ca du phong) roi moi sang bo phat 2: khong ngoi cho bo phat 2 tren link da chet
    var step = -1, ctl = null, dead_ = {};   // link AVPlay bao khong ket noi duoc -> <video> khoi thu lai

    function buffering(b) { if (g === gen && handlers.onBuffering) handlers.onBuffering(b); }
    function next(why) {
      if (g !== gen) return;
      if (why) tried.push(why);
      teardown();
      step++;
      while (step < plan.length && plan[step].eng === 'video' && dead_[plan[step].url]) step++;
      if (step >= plan.length) {
        buffering(false);
        probe(urls[0], function (res) {       // cho biet server tra ve gi (403 = chan, 404 = link chet, loi mang = TV khong toi duoc server)
          if (g !== gen) return;
          state = 'error'; tried.push('kiem tra link: ' + res); tried.push('ma ' + BUILD); tr('HET CACH, link: ' + res); flush('LỖI ' + ((Date.now() - t0) / 1000).toFixed(1) + 's');
          if (handlers.onError) handlers.onError({ code: plan.length ? 'fail' : 'noengine', detail: tried.join(' | '), tried: tried });
        });
        return;
      }
      var p = plan[step], fired = false, dead = false;
      tr((p.eng === 'avplay' ? 'AV' : 'VID') + (p.isBackup ? '(dp)' : '') + ' ' + hostOf(p.url));     // dead: buoc nay da ket thuc -> bo qua moi tin hieu tre cua no (AVPlay bao loi 2 lan lam nhay coc, <video> khong bao gio duoc thu)
      function started() {
        if (g !== gen || fired || dead) return;
        fired = true; clearTimeout(timers.start); state = 'playing'; tr('LÊN HÌNH'); delete memo.bad[hostOf(p.url)]; if (p.url !== ch.url || memo.ok[ch.url]) memo.ok[ch.url] = p.url; saveMemo(); flush('OK ' + ((Date.now() - t0) / 1000).toFixed(1) + 's');
        if (handlers.onPlaying) handlers.onPlaying({ engine: p.eng, backup: p.isBackup, url: p.url });
      }
      function fail(r) { if (g !== gen || dead) return; dead = true; clearTimeout(timers.start); if (/CONNECTION_FAILED|timeout|TypeMismatch/.test(String(r))) { memo.bad[hostOf(p.url)] = Date.now(); saveMemo(); if (p.eng === 'avplay') dead_[p.url] = 1; }
      tr('lỗi ' + String(r).replace(/^avplay (avplay )?/, '').slice(0, 38)); next(p.eng + ': ' + r); }   // loi luc dang phat cung chuyen sang link/bo phat ke tiep
      buffering(true);
      var tmo = (p.eng === 'avplay' && step < plan.length - 1) ? AV_FIRST_TIMEOUT : START_TIMEOUT;   // con bo phat khac de thu -> khong ngoi cho AVPlay het 15 giay
      timers.start = setTimeout(function () { if (!fired) fail('timeout'); }, tmo);
      try { ctl = p.eng === 'avplay' ? avEngine(p.url, ch, g, started, fail, buffering) : vidEngine(p.url, ch, g, started, fail, buffering); }
      catch (ex) { fail('loi ' + (ex && ex.message)); }
    }
    next('');
    var self = { ctl: function () { return ctl; } };
    P._ctl = self;
  }

  var P = {
    init: init, play: play, engineOrder: engineOrder,
    setPrefs: function (m) { prefs = m || {}; },
    /** Doi ty le hinh ngay khi dang phat; chat luong chi co hieu luc tu lan phat ke tiep. */
    setOptions: function (o) {
      if (o.aspect) opts.aspect = o.aspect;
      if (o.quality) opts.quality = o.quality;
      if (o.engine) opts.engine = o.engine;
      if (vid) vid.style.objectFit = VID_FIT[opts.aspect];
      if (av) { try { av.setDisplayMethod(AV_ASPECT[opts.aspect]); } catch (e) { } }
    },
    stop: function () { gen++; teardown(); cur = null; state = 'idle'; },
    pause: function () { var c = P._ctl && P._ctl.ctl(); if (c) c.pause(); },
    resume: function () { var c = P._ctl && P._ctl.ctl(); if (c) c.resume(); },
    height: function () { var c = P._ctl && P._ctl.ctl(); var h = c ? c.height() : 0; if (h) lastH = h; return h || lastH; },
    state: function () { return state; },
    current: function () { return cur; },
    hasAvplay: hasAvplay
  };
  ST.player = P;
})(window);
