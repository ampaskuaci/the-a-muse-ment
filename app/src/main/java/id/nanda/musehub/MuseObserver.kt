package id.nanda.musehub

/**
 * Skrip pengamat pasif untuk halaman Muse di setiap slot.
 * Tidak mengirim permintaan apa pun ke server: hanya membaca halaman (DOM)
 * dan respons yang memang diminta halaman Muse sendiri, lalu melapor ke
 * aplikasi lewat objek window.MuseHub.
 */
object MuseObserver {
    val JS = """
(function () {
  if (window.__museHubObs) return;
  window.__museHubObs = true;
  function hub() { return window.MuseHub; }

  // 1) Status VM & sesi: amati respons /api/session yang diminta halaman sendiri.
  var rawFetch = window.fetch;
  if (rawFetch) {
    window.fetch = function (input) {
      var url = typeof input === "string" ? input : (input && input.url) || "";
      return rawFetch.apply(this, arguments).then(function (res) {
        try {
          if (url.indexOf("/api/session") !== -1) {
            if (res.status === 401) {
              hub() && hub().onSession("", "", true);
            } else {
              res.clone().json().then(function (d) {
                hub() && hub().onSession(
                  String((d && (d.vm_state || d.status)) || ""),
                  String((d && d.vm_name) || ""), false);
              }).catch(function () {});
            }
          } else if (res.status === 401 && url.indexOf("/api/") !== -1) {
            hub() && hub().onSession("", "", true);
          }
        } catch (e) {}
        return res;
      });
    };
  }

  // 2) Nama akun, approval tertunda, pesan masuk: baca dari tampilan halaman.
  var MSG = '[aria-label*="Assistant message" i], [data-testid*="assistant-message" i]';
  var settled = false, lastCount = 0, lastName = "", lastAppr = -1, lastHref = location.href;

  function scan() {
    try {
      var m = (document.title || "").match(/Chat\s*[\u2014\-]\s*(.+)$/i);
      var name = m ? m[1].trim() : "";
      if (name && name !== lastName) { lastName = name; hub() && hub().onIdentity(name); }

      var panel = document.querySelector('[data-testid="hatch-status-panel-sliding-surface"]');
      if (panel) {
        var am = (panel.innerText || "").match(/Approvals?\s*\(?(\d+)\)?/i);
        var a = am ? parseInt(am[1], 10) : 0;
        if (a !== lastAppr) { lastAppr = a; hub() && hub().onApprovals(a); }
      }

      var msgs = document.querySelectorAll(MSG);
      var c = msgs.length;
      if (!settled || location.href !== lastHref) {
        lastHref = location.href;
        lastCount = c;
        return;
      }
      if (c > lastCount) {
        lastCount = c;
        var last = msgs[c - 1];
        hub() && hub().onAssistant(((last && last.innerText) || "").trim().slice(0, 140));
      } else if (c < lastCount) {
        lastCount = c;
      }
    } catch (e) {}
  }

  var timer = null;
  function start() {
    new MutationObserver(function () {
      clearTimeout(timer);
      timer = setTimeout(scan, 700);
    }).observe(document.documentElement, { childList: true, subtree: true, characterData: true });
    setTimeout(function () { scan(); settled = true; }, 3000);
  }
  if (document.documentElement) start();
  else document.addEventListener("DOMContentLoaded", start);
})();
""".trimIndent()
}
