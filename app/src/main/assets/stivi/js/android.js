/* Cau noi Android cho STivi. App Android (neu muon) khai bao JavascriptInterface ten "AndroidHost" co ham exit().
 * Gui phim tu Java/Kotlin: webView.evaluateJavascript("stiviKey(10009)", null)
 *   10009 = Back, 427 = CH+, 428 = CH-, 403 = Do, 404 = Xanh la, 405 = Vang, 406 = Xanh duong */
(function (W) {
  'use strict';
  function send(type, code) {
    var e = document.createEvent('Event'); e.initEvent(type, true, true);
    Object.defineProperty(e, 'keyCode', { get: function () { return code; } });
    (document.activeElement || document.body).dispatchEvent(e);
  }
  W.stiviKey = function (code) { send('keydown', code); send('keyup', code); };
  /* Du phong: neu WebView bo qua <meta viewport> (do rong layout != 1920) thi thu/phong bang CSS zoom de giao dien luon vua man hinh. */
  function fit() {
    try {
      var lw = document.documentElement.clientWidth;
      if (lw && Math.abs(lw - 1920) > 40) document.documentElement.style.zoom = String(lw / 1920);
    } catch (e) { }
  }
  window.addEventListener('load', fit, false);
  window.addEventListener('resize', function () { document.documentElement.style.zoom = ''; fit(); }, false);
  W.tizen = { application: { getCurrentApplication: function () { return { exit: function () { if (W.AndroidHost) W.AndroidHost.exit(); } }; } } };
})(window);
