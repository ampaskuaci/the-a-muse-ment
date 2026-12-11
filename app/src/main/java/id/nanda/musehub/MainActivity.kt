package id.nanda.musehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Tiga tab dalam satu Activity:
 *  - Akun: slot akun Muse (maks. 10), tiap slot WebView berprofil terpisah.
 *  - Monitor: status semua slot (VM, pesan masuk, approval, agen diam) + bangunkan agen.
 *  - Muse Talk: web musetalk-bridge (MIT) terhubung ke Supabase milikmu.
 * Semua WebView ditumpuk di satu FrameLayout dan tetap hidup saat berpindah.
 * Pengamatan slot bersifat pasif (baca halaman), tanpa permintaan tambahan ke server.
 */
class MainActivity : ComponentActivity() {

    private lateinit var store: SlotStore
    private lateinit var stage: FrameLayout
    private lateinit var home: ScrollView
    private lateinit var homeList: LinearLayout
    private lateinit var monitor: ScrollView
    private lateinit var monitorList: LinearLayout
    private lateinit var talkView: WebView
    private lateinit var ui: Ui
    private lateinit var tabHome: LinearLayout
    private lateinit var tabMonitor: LinearLayout
    private lateinit var tabTalk: LinearLayout

    private val slotViews = mutableMapOf<Int, WebView>()
    private val states = mutableMapOf<Int, SlotState>()
    private val handler = Handler(Looper.getMainLooper())
    private var current: View? = null
    private var resumed = false
    private var multiProfile = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var notifCallback: ((Boolean) -> Unit)? = null

    private val fileLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            fileCallback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            )
            fileCallback = null
        }

    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notifCallback?.invoke(granted)
            notifCallback = null
        }

    private val idleChecker = object : Runnable {
        override fun run() {
            checkIdle()
            if (current === monitor) renderMonitor()
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SlotStore(this)
        Notifier.createChannel(this)
        multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

        ui = Ui(this)
        window.statusBarColor = Palette.BG
        window.navigationBarColor = Palette.BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BG)
        }
        stage = FrameLayout(this)
        root.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val nav = ui.row().apply {
            background = ui.rounded(Palette.SURFACE, 24, Palette.BORDER)
            setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6))
        }
        tabHome = navItem("👥", "Akun") { showHome() }
        tabMonitor = navItem("📊", "Monitor") { showMonitor() }
        tabTalk = navItem("💬", "Muse Talk") { showView(talkView) }
        for (t in listOf(tabHome, tabMonitor, tabTalk)) nav.addView(t, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val navWrap = FrameLayout(this).apply {
            setBackgroundColor(Palette.BG)
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(12))
            addView(nav)
        }
        root.addView(navWrap, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(root)

        talkView = createTalkView()
        stage.addView(talkView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        homeList = ui.column(16, 20)
        home = ScrollView(this).apply { setBackgroundColor(Palette.BG); addView(homeList) }
        stage.addView(home, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        monitorList = ui.column(16, 20)
        monitor = ScrollView(this).apply { setBackgroundColor(Palette.BG); addView(monitorList) }
        stage.addView(monitor, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        showHome()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val c = current
                when {
                    c is WebView && c !== talkView && c.canGoBack() -> c.goBack()
                    c !== home -> showHome()
                    else -> moveTaskToBack(true) // jangan tutup, supaya slot tetap hidup
                }
            }
        })

        if (!store.askedNotification) {
            store.askedNotification = true
            askNotificationPermission { }
        }
        handler.postDelayed(idleChecker, 60_000)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.getStringExtra(Notifier.EXTRA_OPEN)) {
            "talk" -> showView(talkView)
            "slot" -> {
                val id = intent.getIntExtra(Notifier.EXTRA_SLOT, -1)
                if (store.slots().any { it.id == id }) openSlot(id)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        (current as? WebView)?.let { v -> slotIdOf(v)?.let { states[it]?.unread = 0 } }
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        CookieManager.getInstance().flush()
        if (multiProfile) {
            slotViews.keys.forEach { id ->
                try {
                    ProfileStore.getInstance().getOrCreateProfile(profileName(id)).cookieManager.flush()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        slotViews.values.forEach { it.destroy() }
        talkView.destroy()
        super.onDestroy()
    }

    // ---------- Navigasi ----------

    private fun showView(v: View) {
        if (current !== v) current?.clearFocus()
        v.bringToFront()
        stage.requestLayout()
        stage.invalidate()
        current = v
        if (v is WebView) {
            v.requestFocus()
            slotIdOf(v)?.let { states[it]?.unread = 0 }
        }
        setTab(tabHome, v !== monitor && v !== talkView)
        setTab(tabMonitor, v === monitor)
        setTab(tabTalk, v === talkView)
    }

    private fun showHome() {
        renderHome()
        showView(home)
    }

    private fun showMonitor() {
        renderMonitor()
        showView(monitor)
    }

    private fun refreshLists() {
        if (current === home) renderHome()
        if (current === monitor) renderMonitor()
    }

    private fun isViewing(id: Int) = resumed && current != null && current === slotViews[id]

    private fun slotIdOf(v: View): Int? = slotViews.entries.firstOrNull { it.value === v }?.key

    private fun displayName(slot: Slot): String {
        val detected = store.detectedName(slot.id)
        return if (detected.isNotEmpty()) "${slot.name} · $detected" else slot.name
    }

    // ---------- Komponen bersama ----------

    private fun navItem(icon: String, label: String, onClick: () -> Unit) = ui.column(0, 8).apply {
        gravity = android.view.Gravity.CENTER_HORIZONTAL
        addView(ui.text(icon, 18f).apply { gravity = android.view.Gravity.CENTER })
        addView(ui.text(label, 11.5f, Palette.MUTED, bold = true).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(0, ui.dp(4), 0, 0)
        })
        ui.ripple(this, 18)
        setOnClickListener { onClick() }
    }

    private fun setTab(tab: LinearLayout, active: Boolean) {
        tab.background = if (active) ui.rounded(Palette.BRAND_SOFT, 18) else null
        tab.getChildAt(0).alpha = if (active) 1f else 0.55f
        (tab.getChildAt(1) as TextView).setTextColor(if (active) Palette.BRAND_TEXT else Palette.MUTED)
    }

    private fun header(title: String, subtitle: String) = ui.column(4, 4).apply {
        addView(ui.text(title, 28f, Palette.TEXT, bold = true))
        addView(ui.text(subtitle, 13.5f, Palette.MUTED).apply { setPadding(0, ui.dp(6), 0, 0) })
    }

    private fun isIdle(s: SlotState) =
        System.currentTimeMillis() - s.lastActivity >= store.idleMinutes * 60_000L

    private fun ago(time: Long): String {
        val mins = (System.currentTimeMillis() - time) / 60_000
        return when {
            mins < 1 -> "baru saja"
            mins < 60 -> "$mins menit lalu"
            else -> "${mins / 60} jam ${mins % 60} menit lalu"
        }
    }

    /** Kartu akun. detailed = versi Monitor (status VM, aktivitas, tombol Bangunkan). */
    private fun slotCard(slot: Slot, detailed: Boolean): View {
        val s = states[slot.id]
        val detected = store.detectedName(slot.id)
        val card = ui.card { openSlot(slot.id) }
        if (!detailed) card.setOnLongClickListener { slotMenu(slot); true }

        val top = ui.row()
        top.addView(ui.avatar(detected.ifEmpty { slot.name }, slot.id))
        val col = ui.column(12, 0)
        col.addView(ui.text(slot.name, 15.5f, Palette.TEXT, bold = true, lines = 1))
        val sub = when {
            detected.isNotEmpty() -> detected
            s == null -> "Ketuk untuk membuka dan login"
            else -> "Memuat akun…"
        }
        col.addView(ui.text(sub, 12.5f, Palette.MUTED, lines = 1).apply { setPadding(0, ui.dp(4), 0, 0) })
        top.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (detailed && s != null) top.addView(ui.smallButton("Bangunkan") { wakeSlot(slot) })
        else top.addView(ui.text("›", 24f, Palette.MUTED))
        card.addView(top)

        val chips = ui.row().apply { setPadding(0, ui.dp(12), 0, 0) }
        fun chip(v: TextView) {
            if (chips.childCount > 0) chips.addView(ui.hgap(6))
            chips.addView(v)
        }
        if (s == null) {
            chip(ui.chip("Belum dibuka", Palette.MUTED, Palette.NEUTRAL_SOFT))
        } else {
            if (s.expired) chip(ui.chip("Sesi habis", Palette.DANGER, Palette.DANGER_SOFT))
            else chip(ui.chip("● Aktif", Palette.OK, Palette.OK_SOFT))
            if (s.unread > 0) chip(ui.chip("💬 ${s.unread}", Palette.BRAND_TEXT, Palette.BRAND_SOFT))
            if (s.approvals > 0) chip(ui.chip("✋ ${s.approvals}", Palette.WARN, Palette.WARN_SOFT))
            if (isIdle(s)) chip(ui.chip("💤 Diam", Palette.WARN, Palette.WARN_SOFT))
        }
        card.addView(chips)

        if (detailed && s != null) {
            val vm = when {
                s.expired -> "Sesi habis, buka slot untuk login ulang"
                s.vmState.isNotEmpty() -> "VM ${s.vmState}" + if (s.vmName.isNotEmpty()) " · ${s.vmName}" else ""
                else -> "Status VM belum terbaca"
            }
            card.addView(
                ui.text("$vm\nAktivitas terakhir ${ago(s.lastActivity)}", 12.5f, Palette.TEXT_2)
                    .apply { setPadding(0, ui.dp(10), 0, 0) }
            )
        }
        return card
    }

    // ---------- Halaman Akun ----------

    private fun renderHome() {
        homeList.removeAllViews()
        val slots = store.slots()
        homeList.addView(header("Muse Hub", "${slots.size} akun tersimpan · ${states.size} sedang aktif"))
        if (!multiProfile) {
            homeList.addView(
                ui.banner(
                    "WebView di HP ini belum mendukung multi-profil, jadi semua slot berbagi login. " +
                        "Perbarui \"Android System WebView\" di Play Store.", Palette.WARN, Palette.WARN_SOFT
                ), ui.lp(14)
            )
        }

        homeList.addView(ui.section("Akun Muse"))
        if (slots.isEmpty()) {
            homeList.addView(ui.card().apply {
                addView(ui.text("Belum ada akun", 15.5f, Palette.TEXT, bold = true))
                addView(
                    ui.text(
                        "Tambahkan slot pertama lalu login ke Muse di dalamnya. Setiap slot punya login sendiri.",
                        13f, Palette.MUTED
                    ).apply { setPadding(0, ui.dp(6), 0, 0) }
                )
            })
        }
        slots.forEachIndexed { i, slot -> homeList.addView(slotCard(slot, false), ui.lp(if (i == 0) 0 else 10)) }

        if (slots.size < SlotStore.MAX) {
            homeList.addView(ui.primaryButton("＋  Tambah akun") { addSlot() }, ui.lp(16))
        } else {
            homeList.addView(ui.text("Sudah mencapai batas 10 slot.", 12.5f, Palette.MUTED).apply {
                setPadding(ui.dp(4), ui.dp(14), 0, 0)
            })
        }

        homeList.addView(ui.section("Pengaturan"))
        homeList.addView(ui.settingRow("Alamat Muse", store.museUrl) { editMuseUrl() }, ui.lp())
        homeList.addView(
            ui.text("Tekan lama kartu akun untuk ganti nama, muat ulang, atau hapus.", 12f, Palette.MUTED)
                .apply { setPadding(ui.dp(4), ui.dp(14), 0, ui.dp(8)) }
        )
    }

    // ---------- Halaman Monitor ----------

    private fun renderMonitor() {
        monitorList.removeAllViews()
        val slots = store.slots()
        val opened = slots.mapNotNull { sl -> states[sl.id] }
        val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        monitorList.addView(header("Monitor", "Diperbarui pukul $clock"))

        fun tiles(a: View, b: View) = ui.row().apply {
            addView(a, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(ui.hgap(10))
            addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        monitorList.addView(
            tiles(
                ui.statTile("${opened.size}/${slots.size}", "Slot aktif", Palette.OK),
                ui.statTile("${opened.sumOf { it.unread }}", "Pesan masuk", Palette.BRAND_TEXT)
            ), ui.lp(18)
        )
        monitorList.addView(
            tiles(
                ui.statTile("${opened.sumOf { it.approvals }}", "Approval tertunda", Palette.WARN),
                ui.statTile("${opened.count { isIdle(it) }}", "Agen diam", Palette.WARN)
            ), ui.lp(10)
        )
        val expired = opened.count { it.expired }
        if (expired > 0) {
            monitorList.addView(
                ui.banner("$expired akun sesinya habis. Buka slotnya untuk login ulang.", Palette.DANGER, Palette.DANGER_SOFT),
                ui.lp(10)
            )
        }

        monitorList.addView(ui.section("Agen"))
        if (slots.isEmpty()) monitorList.addView(ui.text("Belum ada akun.", 13f, Palette.MUTED))
        slots.forEachIndexed { i, slot -> monitorList.addView(slotCard(slot, true), ui.lp(if (i == 0) 0 else 10)) }

        monitorList.addView(ui.section("Bangunkan agen"))
        monitorList.addView(
            ui.text(
                "Tombol Bangunkan menyalin pesan ke clipboard lalu membuka slotnya. Kamu tinggal tempel dan kirim.",
                12.5f, Palette.MUTED
            ).apply { setPadding(ui.dp(4), 0, 0, ui.dp(10)) }
        )
        monitorList.addView(ui.settingRow("Batas diam", "${store.idleMinutes} menit tanpa aktivitas") { editIdle() }, ui.lp())
        monitorList.addView(ui.settingRow("Template pesan", store.wakeTemplate) { editTemplate() }, ui.lp(10))

        monitorList.addView(ui.section("Perangkat"))
        val mem = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
        val webview = WebViewCompat.getCurrentWebViewPackage(this)?.versionName ?: "?"
        monitorList.addView(ui.card().apply {
            addView(
                ui.text(
                    "RAM tersedia ${mem.availMem / 1_048_576} MB dari ${mem.totalMem / 1_048_576} MB" +
                        if (mem.lowMemory) "  ·  menipis" else "",
                    13.5f, if (mem.lowMemory) Palette.WARN else Palette.TEXT_2
                )
            )
            addView(
                ui.text(
                    "WebView $webview  ·  multi-profil ${if (multiProfile) "aktif" else "tidak didukung"}",
                    12.5f, Palette.MUTED
                ).apply { setPadding(0, ui.dp(8), 0, 0) }
            )
        }, ui.lp())
        monitorList.addView(ui.gap(8))
    }

    private fun wakeSlot(slot: Slot) {
        val name = store.detectedName(slot.id).ifEmpty { slot.name }
        val text = store.wakeTemplate.replace("{nama}", name)
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Muse Hub", text))
        toast("Pesan disalin. Tempel di kolom chat lalu kirim.")
        openSlot(slot.id)
    }

    private fun editIdle() {
        prompt("Batas diam (menit)", store.idleMinutes.toString(), InputType.TYPE_CLASS_NUMBER) { v ->
            store.idleMinutes = v.toIntOrNull()?.coerceIn(5, 1440) ?: store.idleMinutes
            states.values.forEach { it.idleNotified = false }
            renderMonitor()
        }
    }

    private fun editTemplate() {
        prompt("Template pesan ({nama} = nama agen)", store.wakeTemplate, InputType.TYPE_CLASS_TEXT, false) { v ->
            store.wakeTemplate = v
            renderMonitor()
        }
    }

    private fun checkIdle() {
        val limit = store.idleMinutes * 60_000L
        val now = System.currentTimeMillis()
        for (slot in store.slots()) {
            val s = states[slot.id] ?: continue
            if (!s.idleNotified && now - s.lastActivity >= limit) {
                s.idleNotified = true
                Notifier.showSlot(
                    this, slot.id, Notifier.KIND_IDLE,
                    "${displayName(slot)} diam",
                    "Tidak ada aktivitas selama ${store.idleMinutes} menit. Ketuk untuk membuka."
                )
            }
        }
    }

    // ---------- Slot akun ----------

    private fun openSlot(id: Int) {
        val wv = slotViews.getOrPut(id) {
            states.getOrPut(id) { SlotState() }
            createSlotView(id).also {
                stage.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
        }
        showView(wv)
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun createSlotView(id: Int): WebView {
        val wv = WebView(this)
        // Profil harus dipasang sebelum method WebView lain dipanggil.
        if (multiProfile) WebViewCompat.setProfile(wv, profileName(id))
        baseSettings(wv)
        val cookies = if (multiProfile) {
            ProfileStore.getInstance().getOrCreateProfile(profileName(id)).cookieManager
        } else {
            CookieManager.getInstance()
        }
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, true)

        wv.addJavascriptInterface(SlotBridge(id), "MuseHub")
        val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        if (docStart) {
            val u = Uri.parse(store.museUrl)
            val rules = setOf("${u.scheme}://${u.host}", "${u.scheme}://*.${u.host}")
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, MuseObserver.JS, rules)
            } catch (_: Exception) {
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme ?: return false
                if (scheme == "http" || scheme == "https") return false
                openExternal(request.url)
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!docStart) view.evaluateJavascript(MuseObserver.JS, null)
            }
        }
        wv.webChromeClient = chromeClient()
        wv.loadUrl(store.museUrl)
        return wv
    }

    /** Laporan dari skrip pengamat di halaman Muse. Dipanggil di thread latar. */
    inner class SlotBridge(private val id: Int) {
        @JavascriptInterface
        fun onIdentity(name: String) = runOnUiThread {
            val clean = name.take(40)
            if (clean.isNotEmpty() && clean != store.detectedName(id)) {
                store.setDetectedName(id, clean)
                refreshLists()
            }
        }

        @JavascriptInterface
        fun onAssistant(preview: String) = runOnUiThread {
            val s = states[id] ?: return@runOnUiThread
            s.lastActivity = System.currentTimeMillis()
            s.idleNotified = false
            if (!isViewing(id)) {
                s.unread++
                val slot = store.slots().firstOrNull { it.id == id } ?: return@runOnUiThread
                Notifier.showSlot(
                    this@MainActivity, id, Notifier.KIND_MESSAGE,
                    displayName(slot), preview.ifEmpty { "Pesan baru dari Muse" }
                )
            }
            refreshLists()
        }

        @JavascriptInterface
        fun onApprovals(count: Int) = runOnUiThread {
            val s = states[id] ?: return@runOnUiThread
            val grew = count > s.approvals
            s.approvals = count.coerceAtLeast(0)
            if (grew && !isViewing(id)) {
                val slot = store.slots().firstOrNull { it.id == id } ?: return@runOnUiThread
                Notifier.showSlot(
                    this@MainActivity, id, Notifier.KIND_APPROVAL,
                    "${displayName(slot)} menunggu persetujuan", "$count approval tertunda. Ketuk untuk membuka."
                )
            }
            refreshLists()
        }

        @JavascriptInterface
        fun onSession(vmState: String, vmName: String, expired: Boolean) = runOnUiThread {
            val s = states[id] ?: return@runOnUiThread
            val newlyExpired = expired && !s.expired
            s.expired = expired
            if (vmState.isNotEmpty()) s.vmState = vmState.take(30)
            if (vmName.isNotEmpty()) s.vmName = vmName.take(40)
            if (newlyExpired) {
                val slot = store.slots().firstOrNull { it.id == id } ?: return@runOnUiThread
                Notifier.showSlot(
                    this@MainActivity, id, Notifier.KIND_EXPIRED,
                    "${displayName(slot)}: sesi habis", "Buka slot ini untuk login ulang."
                )
            }
            refreshLists()
        }
    }

    private fun addSlot() {
        val slot = store.add()
        openSlot(slot.id)
    }

    private fun slotMenu(slot: Slot) {
        AlertDialog.Builder(this)
            .setTitle(displayName(slot))
            .setItems(arrayOf("Ganti nama", "Muat ulang", "Hapus slot")) { _, which ->
                when (which) {
                    0 -> prompt("Nama slot", slot.name) { store.rename(slot.id, it); renderHome() }
                    1 -> slotViews[slot.id]?.reload()
                    2 -> confirmDelete(slot)
                }
            }
            .show()
    }

    private fun confirmDelete(slot: Slot) {
        AlertDialog.Builder(this)
            .setTitle("Hapus ${slot.name}?")
            .setMessage("Login dan data slot ini ikut dihapus.")
            .setPositiveButton("Hapus") { _, _ -> deleteSlot(slot.id) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun deleteSlot(id: Int) {
        slotViews.remove(id)?.let {
            stage.removeView(it)
            it.destroy()
        }
        states.remove(id)
        store.remove(id)
        if (multiProfile) {
            stage.postDelayed({
                try {
                    ProfileStore.getInstance().deleteProfile(profileName(id))
                } catch (_: Exception) {
                }
            }, 500)
        }
        showHome()
    }

    private fun editMuseUrl() {
        prompt("Alamat Muse", store.museUrl, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) { url ->
            store.museUrl = if (url.startsWith("http")) url else "https://$url"
            renderHome()
            toast("Berlaku untuk slot yang dibuka berikutnya")
        }
    }

    // ---------- Muse Talk ----------

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun createTalkView(): WebView {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        val wv = WebView(this)
        baseSettings(wv)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == ASSET_HOST) return false
                openExternal(request.url)
                return true
            }
        }
        wv.webChromeClient = chromeClient()
        wv.addJavascriptInterface(TalkBridge(), "AndroidTalk")
        wv.loadUrl(TALK_URL)
        return wv
    }

    inner class TalkBridge {
        @JavascriptInterface
        fun permission(): String = if (Notifier.canPost(this@MainActivity)) "granted" else "default"

        @JavascriptInterface
        fun requestPermission(id: String) {
            val safeId = id.filter { it.isDigit() }
            runOnUiThread {
                askNotificationPermission { ok ->
                    val result = if (ok) "granted" else "denied"
                    talkView.evaluateJavascript("window.__androidNotifResolve('$safeId','$result')", null)
                }
            }
        }

        @JavascriptInterface
        fun notify(title: String, body: String, tag: String) {
            Notifier.show(this@MainActivity, title, body, tag)
        }
    }

    private fun askNotificationPermission(done: (Boolean) -> Unit) {
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            done(Notifier.canPost(this))
            return
        }
        notifCallback = done
        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // ---------- WebView umum ----------

    private fun baseSettings(wv: WebView) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
        }
    }

    private fun chromeClient() = object : WebChromeClient() {
        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = filePathCallback
            try {
                fileLauncher.launch(fileChooserParams.createIntent())
            } catch (_: Exception) {
                fileCallback = null
                filePathCallback.onReceiveValue(null)
                toast("Tidak ada aplikasi pemilih file")
            }
            return true
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            toast("Tidak bisa membuka tautan")
        }
    }

    // ---------- UI kecil ----------

    private fun prompt(
        title: String,
        value: String,
        type: Int = InputType.TYPE_CLASS_TEXT,
        singleLine: Boolean = true,
        onOk: (String) -> Unit
    ) {
        val input = EditText(this).apply {
            setText(value)
            inputType = if (singleLine) type else type or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            if (singleLine) setSingleLine() else minLines = 3
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Simpan") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) onOk(text)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        const val ASSET_HOST = "appassets.androidplatform.net"
        const val TALK_URL = "https://$ASSET_HOST/assets/musetalk/index.html"
        fun profileName(id: Int) = "slot_$id"
    }
}
