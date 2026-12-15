/* STivi - danh sach kenh truot tu trai (C4) + ao hoa dong (C5): chi dung VIS phan tu DOM co dinh, tai dung lai khi cuon,
 * nen vai nghin kenh van muot tren TV doi 2019. Tu an sau 5 giay khong bam phim. Chi dung ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};
  var D = W.document;
  var VIS = 11, HIDE_MS = 5000;

  /** Vi tri dong dau (top) de con tro luon nam trong cua so VIS dong: cuon it nhat co the. */
  function scrollTop(cursor, top, vis, n) {
    if (n <= vis) return 0;
    if (cursor < top) top = cursor;
    else if (cursor >= top + vis) top = cursor - vis + 1;
    return Math.max(0, Math.min(top, n - vis));
  }
  /** Khi vua mo: dua con tro ra giua cua so. */
  function centerTop(cursor, vis, n) { return Math.max(0, Math.min(cursor - Math.floor(vis / 2), Math.max(0, n - vis))); }

  var el = null, btn = null, sbtn = null, hd = null, rows = [], cnt = null, S = { open: false, list: [], cursor: 0, top: 0, playing: -1, logos: false, slowLogo: 0, hideT: 0, onPick: null, onClose: null, label: '', mark: null };

  function build() {
    el = D.getElementById('list');
    var bar = D.createElement('div'); bar.className = 'lbtns'; el.appendChild(bar);
    btn = D.createElement('div'); btn.className = 'lbtn'; btn.textContent = '⇄ ĐỔI CHẾ ĐỘ'; bar.appendChild(btn);
    btn.onclick = function () { if (S.onMode) S.onMode(); };
    sbtn = D.createElement('div'); sbtn.className = 'lbtn'; sbtn.textContent = '⇅ SẮP XẾP KÊNH'; bar.appendChild(sbtn);
    sbtn.onclick = function () { if (S.onSort) S.onSort(); };
    hd = D.createElement('div'); hd.className = 'lhd'; hd.textContent = 'DANH SÁCH KÊNH'; el.appendChild(hd);
    var box = D.createElement('div'); box.className = 'lrows'; el.appendChild(box);
    for (var i = 0; i < VIS; i++) {
      var r = D.createElement('div'); r.className = 'lrow';
      var n = D.createElement('span'); n.className = 'ln';
      var img = D.createElement('img'); img.className = 'lg'; img.onerror = function () { this.style.visibility = 'hidden'; };
      img.onload = function () { var d = this._t ? Date.now() - this._t : 0; if (d > 2000 && S.slowLogo < 8) { S.slowLogo++; try { ST.diag.log('Logo chậm', d + 'ms · ' + String(this.src).replace(/^https?:\/\//, '').slice(0, 60)); } catch (e) { } } };
      var nm = D.createElement('span'); nm.className = 'lnm';
      var fv = D.createElement('span'); fv.className = 'lf';
      r.appendChild(n); r.appendChild(img); r.appendChild(nm); r.appendChild(fv); box.appendChild(r);
      rows.push({ el: r, n: n, img: img, nm: nm, fv: fv, src: '' });
    }
    cnt = D.createElement('div'); cnt.className = 'lcnt'; el.appendChild(cnt);
  }

  function applyLogos() {
    clearTimeout(S.logoT);
    for (var r = 0; r < VIS; r++) {
      var row = rows[r]; if (row.want === undefined || row.want === row.src) continue;
      row.src = row.want;
      if (row.want) { row.img.style.visibility = 'visible'; row.img._t = Date.now(); row.img.src = row.want; } else { row.img.style.visibility = 'hidden'; row.img.removeAttribute('src'); }
    }
  }
  function scheduleLogos() { clearTimeout(S.logoT); S.logoT = setTimeout(applyLogos, 180); }

  function paint() {
    var t0 = Date.now(), need = false;
    btn.className = 'lbtn' + (S.onBtn === 1 ? ' sel' : '');
    sbtn.className = 'lbtn' + (S.onBtn === 2 ? ' sel' : '');
    for (var r = 0; r < VIS; r++) {
      var row = rows[r], idx = S.top + r, ch = S.list[idx];
      if (!ch) { row.el.style.display = 'none'; continue; }
      row.el.style.display = '';
      row.el.className = 'lrow' + (idx === S.cursor && !S.onBtn ? ' sel' : '') + (idx === S.playing ? ' cur' : '');
      row.n.textContent = ch.n;
      row.nm.textContent = ch.name;
      row.fv.textContent = S.mark ? S.mark(ch) : '';
      var src = S.logos ? (ch.logo || '') : '';
      row.want = src;
      if (src !== row.src) { row.img.style.visibility = 'hidden'; need = true; }   // doi kenh: an logo cu, nap logo moi sau khi het cuon (khong goi 11 anh moi lan bam phim)
    }
    if (need) { if (S.logoNow) applyLogos(); else scheduleLogos(); }
    hd.textContent = 'DANH SÁCH KÊNH' + (S.label ? ' · ' + S.label : '');
    cnt.textContent = (S.list.length ? S.cursor + 1 : 0) + ' / ' + S.list.length;
    var dt = Date.now() - t0; if (dt > 60) { try { ST.diag.log('Danh sách', 'vẽ ' + dt + 'ms'); } catch (e) { } }
  }

  function touch() { clearTimeout(S.hideT); if (S.frozen) return; S.hideT = setTimeout(close, HIDE_MS); }

  /** open(list, cursorIdx, playingIdx, {onPick(idx), onClose()}) */
  function open(list, cursor, playing, cb, label) {
    if (!el) build();
    cb = cb || {};
    S.list = list; S.cursor = Math.max(0, Math.min(cursor, list.length - 1)); S.playing = playing;
    S.top = centerTop(S.cursor, VIS, list.length); S.onPick = cb.onPick || null; S.onClose = cb.onClose || null; S.mark = cb.mark || null; S.onMode = cb.onMode || null; S.onSort = cb.onSort || null; S.onBtn = false; S.frozen = false; S.open = true; S.label = label || '';
    el.className = ''; S.logoNow = true; paint(); S.logoNow = false; touch();
  }
  /** Doi danh sach dang hien (chuyen nhom, B8) ma khong dong bang. */
  function setList(list, cursor, playing, label) {
    S.list = list; S.playing = playing; S.label = label || ''; S.onBtn = false;
    S.cursor = Math.max(0, Math.min(cursor, Math.max(0, list.length - 1)));
    S.top = centerTop(S.cursor, VIS, list.length); S.logoNow = true; paint(); S.logoNow = false; touch();
  }
  function close() {
    if (!S.open) return;
    S.open = false; S.frozen = false; clearTimeout(S.hideT); clearTimeout(S.logoT); el.className = 'hidden';
    for (var r = 0; r < rows.length; r++) { rows[r].src = ''; rows[r].img.removeAttribute('src'); }    // E1: tra bo nho anh logo khi danh sach dong
    if (S.onClose) S.onClose();
  }
  function setCursor(i, center) {
    var n = S.list.length; if (!n) return;
    S.onBtn = false;
    S.cursor = ((i % n) + n) % n;
    S.top = center ? centerTop(S.cursor, VIS, n) : scrollTop(S.cursor, S.top, VIS, n);   // nhay xa (go so) -> dua ra giua; di tung dong -> cuon it nhat
    paint(); touch();
  }
  function focusButton(i) { S.onBtn = i === 2 ? 2 : 1; paint(); touch(); }
  /* Nut "Doi che do" nam tren dong dau: Len o dong dau -> nut; Xuong tu nut -> dong dau; Len tu nut -> dong cuoi. */
  function move(d) {
    var n = S.list.length;
    if (S.onBtn) { if (n) setCursor(d > 0 ? 0 : n - 1, true); return; }
    if (d < 0 && S.cursor === 0) { focusButton(); return; }
    setCursor(S.cursor + d);
  }
  function page(d) { var n = S.list.length, i = S.cursor + d * VIS; setCursor(Math.max(0, Math.min(n - 1, i))); }    // CH+/CH-: cuon tung trang, dung o dau/cuoi
  function jumpToNumber(num) {
    for (var i = 0; i < S.list.length; i++) if (S.list[i].n === num) { setCursor(i, true); return true; }
    return false;
  }
  function pick() { var i = S.cursor; var cb = S.onPick; close(); if (cb) cb(i); }

  ST.list = {
    setLogos: function (on) { S.logos = !!on; for (var r = 0; r < rows.length; r++) { rows[r].src = ''; rows[r].img.removeAttribute('src'); } if (S.open) paint(); },
    open: open, setList: setList, refresh: function () { paint(); touch(); }, current: function () { return S.onBtn ? null : S.list[S.cursor] || null; }, focusButton: focusButton, onButton: function () { return !!S.onBtn; }, buttonIndex: function () { return S.onBtn || 0; },
    freeze: function (on) { S.frozen = !!on; if (on) clearTimeout(S.hideT); else if (S.open) touch(); }, close: close, move: move, page: page, jumpToNumber: jumpToNumber, pick: pick, touch: touch,
    isOpen: function () { return S.open; }, cursor: function () { return S.cursor; }, top: function () { return S.top; },
    VIS: VIS, scrollTop: scrollTop, centerTop: centerTop, rowsInDom: function () { return rows.length; }
  };
})(typeof window !== 'undefined' ? window : global);
if (typeof module !== 'undefined') module.exports = (typeof window !== 'undefined' ? window : global).ST.list;
