/* STivi - popup "Sap xep kenh": chon 1 kenh bat ky roi Len/Xuong de doi cho, bam LUU thi danh sach ben trai theo thu tu moi va danh so lai.
 * Phim: Len/Xuong = di chuyen (da chon kenh thi la DOI CHO kenh do) · OK = chon / tha kenh · CH+/CH- = nhay 10 dong · phim so = toi thang vi tri · Len o dong dau = hang nut LUU / MAC DINH / HUY. Chi dung ES5. */
(function (W) {
  'use strict';
  var ST = W.ST = W.ST || {};
  var D = W.document, VIS = 9, BT = ['LƯU', 'MẶC ĐỊNH', 'HỦY'];
  var K = { UP: 38, DOWN: 40, LEFT: 37, RIGHT: 39, ENTER: 13, BACK: 10009, ESC: 27, GREEN: 404, CHUP: 427, CHDOWN: 428 };
  var el = null, ttl = null, hint = null, cnt = null, rows = [], btns = [], pad = null, armT = 0;
  var S = { open: false, work: [], orig: [], cursor: 0, top: 0, moving: false, from: 0, zone: 'list', btn: 0, cb: null, armed: false };

  function toast(m) { try { ST.app.toast(m); } catch (e) { } }
  function dirty() { for (var i = 0; i < S.work.length; i++) if (S.work[i] !== S.orig[i]) return true; return false; }

  function build() {
    el = D.getElementById('sortBox');
    var box = D.createElement('div'); box.className = 'sb'; el.appendChild(box);
    ttl = D.createElement('div'); ttl.className = 'st'; box.appendChild(ttl);
    hint = D.createElement('div'); hint.className = 'shint'; box.appendChild(hint);
    var bar = D.createElement('div'); bar.className = 'sbtns'; box.appendChild(bar);
    for (var b = 0; b < BT.length; b++) {
      var bt = D.createElement('div'); bt.className = 'sbtn'; bt.textContent = BT[b]; bt._i = b;
      bt.onclick = function () { S.zone = 'btn'; S.btn = this._i; act(this._i); };
      bar.appendChild(bt); btns.push(bt);
    }
    var rw = D.createElement('div'); box.appendChild(rw);
    for (var i = 0; i < VIS; i++) {
      var r = D.createElement('div'), n = D.createElement('span'), nm = D.createElement('span'), g = D.createElement('span');
      n.className = 'sn'; nm.className = 'snm'; g.className = 'sg';
      r.appendChild(n); r.appendChild(nm); r.appendChild(g); rw.appendChild(r);
      rows.push({ el: r, n: n, nm: nm, g: g });
    }
    cnt = D.createElement('div'); cnt.className = 'scnt'; box.appendChild(cnt);
    pad = ST.nav.numpad({
      wait: 1500, max: 3,
      onChange: function (b2) { var nb = D.getElementById('numBox'); nb.textContent = b2; nb.className = b2 ? '' : 'hidden'; },
      onCommit: function (num) { goPos(num); }
    });
  }

  function paint() {
    var n = S.work.length, L = ST.list, r;
    for (r = 0; r < VIS; r++) {
      var idx = S.top + r, ch = S.work[idx], row = rows[r];
      if (!ch) { row.el.style.display = 'none'; continue; }
      var here = idx === S.cursor;
      row.el.style.display = '';
      row.el.className = 'srow' + (here && S.zone === 'list' ? ' sel' : '') + (here && S.moving ? ' mv' : '');
      row.n.textContent = idx + 1;
      row.nm.textContent = ch.name;
      row.g.textContent = here && S.moving ? '▲▼ đang dời' : (ch.group || '');
    }
    for (r = 0; r < btns.length; r++) btns[r].className = 'sbtn' + (S.zone === 'btn' && S.btn === r ? ' sel' : '');
    ttl.innerHTML = 'SẮP XẾP KÊNH' + (dirty() ? '<small>● đã thay đổi · bấm LƯU để áp dụng</small>' : '');
    hint.textContent = S.zone === 'btn' ? 'Trái/Phải: chọn nút · OK: bấm · Xuống: về danh sách'
      : (S.moving ? 'Lên/Xuống: dời kênh · CH+/CH−: dời 10 · Số: dời tới vị trí · OK: thả · Back: hủy dời'
        : 'Chọn kênh cần dời rồi bấm OK · Số: tới vị trí · Lên ở đầu danh sách: nút LƯU');
    cnt.textContent = 'Vị trí ' + (n ? S.cursor + 1 : 0) + ' / ' + n;
  }

  function setCursor(i, center) {
    var n = S.work.length; if (!n) return;
    S.cursor = Math.max(0, Math.min(n - 1, i));
    S.top = center ? ST.list.centerTop(S.cursor, VIS, n) : ST.list.scrollTop(S.cursor, S.top, VIS, n);
    paint();
  }
  /** Dang cam kenh: dua kenh o con tro toi vi tri i (cac kenh khac tu doi cho). */
  function moveTo(i) {
    var n = S.work.length; i = Math.max(0, Math.min(n - 1, i));
    if (i === S.cursor) return;
    var c = S.work.splice(S.cursor, 1)[0]; S.work.splice(i, 0, c);
    S.cursor = i; S.top = ST.list.scrollTop(i, S.top, VIS, n); paint();
  }
  function goPos(num) {
    var n = S.work.length; if (!n) return;
    num = Math.max(1, Math.min(n, num));
    if (S.moving) { moveTo(num - 1); S.top = ST.list.centerTop(S.cursor, VIS, n); paint(); } else setCursor(num - 1, true);
  }

  function open(channels, opts) {
    if (!el) build();
    opts = opts || {};
    S.work = channels.slice(); S.orig = channels.slice(); S.defPos = opts.defPos || null; S.cb = opts;
    S.moving = false; S.zone = 'list'; S.btn = 0; S.armed = false; S.open = true;
    S.cursor = Math.max(0, Math.min(opts.cursor || 0, S.work.length - 1));
    S.top = ST.list.centerTop(S.cursor, VIS, S.work.length);
    el.className = ''; paint();
  }
  function close(save) {
    if (!S.open) return;
    S.open = false; S.moving = false; clearTimeout(armT); pad.cancel(); el.className = 'hidden';
    var cb = S.cb || {};
    if (save && cb.onSave) cb.onSave(S.work.slice());
    if (cb.onClose) cb.onClose();
  }
  function askClose() {
    if (dirty() && !S.armed) {
      S.armed = true; clearTimeout(armT); armT = W.setTimeout(function () { S.armed = false; }, 3000);
      toast('Có thay đổi chưa lưu – bấm Back lần nữa để bỏ, hoặc chọn LƯU'); return;
    }
    close(false);
  }
  function resetDefault() {
    var dp = S.defPos; if (!dp) return;
    S.work.sort(function (a, b) { return dp[a._k] - dp[b._k]; });
    S.moving = false; S.zone = 'list'; S.cursor = 0; S.top = 0; paint();
    toast('Đã về thứ tự mặc định – bấm LƯU để áp dụng');
  }
  function act(i) {
    if (i === 0) { if (!dirty()) { close(false); toast('Thứ tự kênh không đổi'); } else close(true); }
    else if (i === 1) resetDefault();
    else askClose();
  }

  function key(k) {
    S.armed = S.armed && (k === K.BACK || k === K.ESC);
    if (S.zone === 'btn') {
      if (k === K.LEFT) S.btn = Math.max(0, S.btn - 1);
      else if (k === K.RIGHT) S.btn = Math.min(BT.length - 1, S.btn + 1);
      else if (k === K.DOWN) S.zone = 'list';
      else if (k === K.ENTER) { act(S.btn); return; }
      else if (k === K.BACK || k === K.ESC) { askClose(); return; }
      paint(); return;
    }
    if (k === K.UP) {
      if (S.moving) moveTo(S.cursor - 1);
      else if (S.cursor === 0) { S.zone = 'btn'; paint(); }
      else setCursor(S.cursor - 1);
    }
    else if (k === K.DOWN) { if (S.moving) moveTo(S.cursor + 1); else setCursor(S.cursor + 1 >= S.work.length ? 0 : S.cursor + 1, S.cursor + 1 >= S.work.length); }
    else if (k === K.CHUP) { if (S.moving) moveTo(S.cursor + 10); else setCursor(S.cursor + VIS); }
    else if (k === K.CHDOWN) { if (S.moving) moveTo(S.cursor - 10); else setCursor(S.cursor - VIS); }
    else if (k === K.ENTER) {
      if (pad.active()) { pad.commit(); return; }
      S.moving = !S.moving; S.from = S.cursor; paint();
      if (S.moving) toast('Đã chọn "' + S.work[S.cursor].name + '" – Lên/Xuống để dời');
    }
    else if (k === K.GREEN) act(0);
    else if (k === K.BACK || k === K.ESC) {
      if (pad.active()) { pad.cancel(); return; }
      if (S.moving) { var c = S.work.splice(S.cursor, 1)[0]; S.work.splice(S.from, 0, c); S.moving = false; setCursor(S.from, true); }
      else askClose();
    }
    else if ((k >= 48 && k <= 57) || (k >= 96 && k <= 105)) pad.digit(k >= 96 ? k - 96 : k - 48);
  }

  ST.sort = { open: open, close: close, key: key, isOpen: function () { return S.open; } };
})(typeof window !== 'undefined' ? window : global);
