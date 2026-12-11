// ===== ISI DI SINI =====
// Diisi otomatis saat Muse Talk pertama kali dibuka.
// Kosongkan NAMA bila ingin diketik sendiri di aplikasi.
var MUSETALK_DEFAULTS = {
  NAMA: "",
  ALAMAT_SUPABASE: "https://rfhjwfnpujptjtcubuhg.supabase.co",   // contoh: https://abcdefgh.supabase.co
  KUNCI_ANON: "sb_publishable_XYWM6gpeWLT-tLOVVVqvpg_xWBWg2KG"         // kunci anon/publishable, JANGAN service role
};
// =======================

// Jembatan kecil antara web Muse Talk Bridge dan Android.
// - Notification API browser diganti notifikasi Android asli.
// - Halaman dianggap selalu terlihat supaya polling tetap jalan
//   saat kamu sedang di slot akun atau aplikasi di latar belakang.
// - Form koneksi diisi otomatis dari MUSETALK_DEFAULTS.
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

  // Isi otomatis form koneksi bila belum pernah tersambung.
  window.addEventListener("load", function () {
    if (localStorage.getItem("musetalk-bridge-config")) return;
    var d = MUSETALK_DEFAULTS;
    var name = document.getElementById("name");
    var url = document.getElementById("url");
    var key = document.getElementById("key");
    var form = document.getElementById("setup-form");
    if (!name || !url || !key || !form) return;
    if (d.NAMA) name.value = d.NAMA;
    if (d.ALAMAT_SUPABASE) url.value = d.ALAMAT_SUPABASE;
    if (d.KUNCI_ANON) key.value = d.KUNCI_ANON;
    if (d.NAMA && d.ALAMAT_SUPABASE && d.KUNCI_ANON) form.requestSubmit();
  });
})();
