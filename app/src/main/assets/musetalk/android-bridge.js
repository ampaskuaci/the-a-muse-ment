// Jembatan kecil antara web Muse Talk Bridge dan Android.
// - Notification API browser diganti notifikasi Android asli.
// - Halaman dianggap selalu terlihat supaya polling tetap jalan
//   saat kamu sedang di slot akun atau aplikasi di latar belakang.
(function () {
  if (!window.AndroidTalk) return;

  try {
    Object.defineProperty(document, "hidden", { configurable: true, get: function () { return false; } });
    Object.defineProperty(document, "visibilityState", { configurable: true, get: function () { return "visible"; } });
  } catch (e) {}

  var pending = {};
  var seq = 0;
  window.__androidNotifResolve = function (id, result) {
    var resolve = pending[id];
    delete pending[id];
    if (resolve) resolve(result);
  };

  function AndroidNotification(title, options) {
    options = options || {};
    this.onclick = null;
    AndroidTalk.notify(String(title || ""), String(options.body || ""), String(options.tag || ""));
  }
  AndroidNotification.prototype.close = function () {};
  Object.defineProperty(AndroidNotification, "permission", {
    get: function () { return AndroidTalk.permission(); }
  });
  AndroidNotification.requestPermission = function () {
    return new Promise(function (resolve) {
      var id = String(++seq);
      pending[id] = resolve;
      AndroidTalk.requestPermission(id);
    });
  };
  window.Notification = AndroidNotification;
})();
