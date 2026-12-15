/* STivi - thanh thong tin kenh o day man hinh (C1, C2): so kenh, logo, ten, nhan SD/HD/FHD theo chieu cao video that, dong ho, Dang phat / Tiep theo.
 * Tu an sau 4 giay. Chua co EPG thi hien "Dang phat" va "Tiep theo" nhu QuanTV, khong de trong. Chi dung ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};
  var D = W.document, HIDE_MS = 4000;

  /** Nhan chat luong theo chieu cao video that: HD tu 720p, FHD tu 1080p; chua biet -> ''. */
  function qualityLabel(h) { h = +h || 0; if (h >= 1080) return 'FHD'; if (h >= 720) return 'HD'; if (h > 0) return 'SD'; return ''; }
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function clock(d) { d = d || new Date(); return pad(d.getHours()) + ':' + pad(d.getMinutes()); }
  function esc(s) { return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }

  function hm(sec) { return clock(new Date(sec * 1000)); }
  /** Dong chuong trinh: "20:00-21:30 Ten" (lay tu EPG neu co, khong thi tu nowTitle/nextTitle cua kenh). */
  function progLine(p, fallback) {
    if (p) return ': ' + hm(p[0]) + '-' + hm(p[1]) + ' ' + esc(p[2]);
    return fallback ? ': ' + esc(fallback) : '';
  }

  var el = null, hideT = 0, tickT = 0, cur = null, getH = null;

  function paint() {
    if (!el || !cur) return;
    var q = qualityLabel(getH ? getH() : 0), qe = D.getElementById('infoQ');
    qe.textContent = q; qe.className = 'q' + (q ? '' : ' hidden');
    D.getElementById('infoClock').textContent = clock();
  }

  function show(ch, heightFn) {
    el = el || D.getElementById('info');
    cur = ch; getH = heightFn || null;
    var pn = ST.epg ? ST.epg.forChannel(ch, Date.now() / 1000) : { now: null, next: null };
    var logo = ch.logo ? '<img id="infoLogo" src="' + esc(ch.logo) + '" onerror="this.style.display=\'none\'">' : '';
    el.innerHTML =
      '<div class="row1">' + logo + '<span class="num">' + esc(ch.n) + '</span><span class="nm">' + esc(ch.name) + '</span>' +
      '<span id="infoQ" class="q hidden"></span><span id="infoClock" class="clk"></span></div>' +
      '<div class="row2"><span class="k">Đang phát</span>' + progLine(pn.now, ch.nowTitle) + '</div>' +
      '<div class="row3"><span class="k">Tiếp theo</span>' + progLine(pn.next, ch.nextTitle) + '</div>';
    el.className = '';
    paint();
    clearInterval(tickT); tickT = setInterval(paint, 1000);        // chieu cao video thuong co sau 1-2 giay -> cap nhat nhan khi bar dang hien
    clearTimeout(hideT); hideT = setTimeout(hide, HIDE_MS);
  }
  function hide() { if (el) { el.className = 'hidden'; el.innerHTML = ''; } clearInterval(tickT); clearTimeout(hideT); tickT = hideT = 0; }
  function visible() { return !!el && el.className !== 'hidden'; }

  ST.info = { show: show, hide: hide, visible: visible, qualityLabel: qualityLabel, clock: clock };
})(typeof window !== 'undefined' ? window : global);
if (typeof module !== 'undefined') module.exports = (typeof window !== 'undefined' ? window : global).ST.info;
