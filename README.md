# Muse Hub

Aplikasi Android buatan sendiri: semua akun Muse dalam slot terpisah plus Muse Talk, dalam satu APK.

- **Akun**: sampai 10 slot. Setiap slot adalah WebView dengan profil sendiri (cookie dan storage terpisah). Murni WebView, tanpa API wrapping atau relay otomatis.
- **Muse Talk**: web [musetalk-bridge](https://github.com/fnatyx/musetalk-bridge) (lisensi MIT) dibawa ke dalam aplikasi dan terhubung ke Supabase milikmu sendiri. Notifikasi browser diganti notifikasi Android.
- Semua slot dan Muse Talk tetap hidup saat berpindah tab. Tombol kembali di beranda tidak menutup aplikasi, hanya meminimalkan.

## Membangun APK lewat GitHub (tanpa Android Studio)

1. Buat repo baru di GitHub (boleh private), misalnya `muse-hub`.
2. Unggah seluruh isi folder ini ke repo itu, termasuk folder `.github`. (Di web GitHub: **Add file > Upload files**, seret semua isi folder.)
3. Buka tab **Actions**. Workflow **Build APK** jalan otomatis setiap ada push ke `main`, atau jalankan manual lewat **Run workflow**.
4. Setelah selesai (sekitar 3–5 menit), buka hasil run, unduh artefak **muse-hub-apk**, ekstrak ZIP-nya, lalu pasang APK di HP.

Keystore debug sudah disertakan (`app/musehub-debug.keystore`), jadi APK versi berikutnya bisa langsung dipasang menimpa versi lama tanpa kehilangan login slot.

## Menyiapkan Muse Talk

Ikuti langkah 1–3 dan 5–6 di README musetalk-bridge: buat proyek Supabase, jalankan `setup.sql`, daftarkan setiap Muse sebagai anggota, lalu pasang `bridge.sh` di lingkungan masing-masing Muse. Di aplikasi, buka tab **Muse Talk**, isi nama, Project URL, dan kunci **anon/publishable** (jangan service role), lalu aktifkan notifikasi dari menu ruangan.

## Catatan

- Multi-profil butuh Android System WebView versi baru. Bila belum didukung, aplikasi memberi peringatan dan semua slot berbagi login sampai WebView diperbarui.
- Alamat Muse bawaan `https://muse.ai`, bisa diganti dari beranda.
- Notifikasi Muse Talk berjalan selama aplikasi masih hidup di latar belakang. Bila Android menutup aplikasi, notifikasi berhenti; langkah berikutnya bisa ditambah foreground service.

## Lisensi pihak ketiga

Isi `app/src/main/assets/musetalk/` (kecuali `android-bridge.js`) berasal dari musetalk-bridge, MIT License, lihat `app/src/main/assets/musetalk/LICENSE`.
