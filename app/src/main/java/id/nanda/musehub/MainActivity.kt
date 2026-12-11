package id.nanda.musehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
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
import android.widget.Button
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
    private lateinit var tabHome: Button
    private lateinit var tabMonitor: Button
    private lateinit var tabTalk: Button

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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        stage = FrameLayout(this)
        root.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(BAR)
        }
        tabHome = tabButton("Akun") { showHome() }
        tabMonitor = tabButton("Monitor") { showMonitor() }
        tabTalk = tabButton("Muse Talk") { showView(talkView) }
        for (t in listOf(tabHome, tabMonitor, tabTalk)) bar.addView(t, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(root)

        talkView = createTalkView()
        stage.addView(talkView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        homeList = column()
        home = ScrollView(this).apply { setBackgroundColor(BG); addView(homeList) }
        stage.addView(home, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        monitorList = column()
        monitor = ScrollView(this).apply { setBackgroundColor(BG); addView(monitorList) }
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
        tabHome.alpha = if (v === monitor || v === talkView) 0.55f else 1f
        tabMonitor.alpha = if (v === monitor) 1f else 0.55f
        tabTalk.alpha = if (v === talkView) 1f else 0.55f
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

    // ---------- Halaman Akun ----------

    private fun renderHome() {
        homeList.removeAllViews()
        homeList.addView(label("Muse Hub", 24f, true))
        homeList.addView(label("Semua akun Muse dan Muse Talk dalam satu aplikasi.", 14f, false, MUTED))
        if (!multiProfile) {
            homeList.addView(
                label(
                    "WebView di HP ini belum mendukung multi-profil, jadi semua slot berbagi login. " +
                        "Perbarui \"Android System WebView\" di Play Store.", 13f, false, WARN
                )
            )
        }
        spacer(homeList, 12)
        val slots = store.slots()
        for (slot in slots) {
            val s = states[slot.id]
            val badges = buildList {
                if (s == null) add("belum dibuka")
                else {
                    add("aktif")
                    if (s.unread > 0) add("💬 ${s.unread}")
                    if (s.approvals > 0) add("✋ ${s.approvals}")
                    if (s.expired) add("⚠ sesi habis")
                }
            }.joinToString("  ·  ")
            val b = card("${displayName(slot)}\n$badges", dp(64)) { openSlot(slot.id) }
            b.setOnLongClickListener { slotMenu(slot); true }
            homeList.addView(b, rowParams(64))
        }
        if (slots.size < SlotStore.MAX) {
            homeList.addView(card("+ Tambah slot") { addSlot() }, rowParams())
        }
        spacer(homeList, 16)
        homeList.addView(card("Alamat Muse: ${store.museUrl}") { editMuseUrl() }, rowParams())
        homeList.addView(label("Tekan lama slot untuk ganti nama, muat ulang, atau hapus.", 12f, false, MUTED))
    }

    // ---------- Halaman Monitor ----------

    private fun renderMonitor() {
        monitorList.removeAllViews()
        monitorList.addView(label("Monitor", 24f, true))

        val slots = store.slots()
        val opened = slots.mapNotNull { sl -> states[sl.id]?.let { sl to it } }
        val idleLimit = store.idleMinutes * 60_000L
        val now = System.currentTimeMillis()
        val idleCount = opened.count { now - it.second.lastActivity >= idleLimit }
        monitorList.addView(
            label(
                "${opened.size}/${slots.size} slot aktif  ·  💬 ${opened.sumOf { it.second.unread }}  ·  " +
                    "✋ ${opened.sumOf { it.second.approvals }}  ·  💤 $idleCount diam  ·  " +
                    "⚠ ${opened.count { it.second.expired }} sesi habis",
                14f, false, MUTED
            )
        )
        spacer(monitorList, 8)

        for (slot in slots) {
            val s = states[slot.id]
            val detail = if (s == null) {
                "Belum dibuka"
            } else {
                val mins = (now - s.lastActivity) / 60_000
                val vm = when {
                    s.expired -> "⚠ sesi habis, login ulang"
                    s.vmState.isNotEmpty() -> "VM: ${s.vmState}" + if (s.vmName.isNotEmpty()) " (${s.vmName})" else ""
                    else -> "VM: belum terbaca"
                }
                val idle = if (now - s.lastActivity >= idleLimit) "  💤 DIAM" else ""
                "$vm\n💬 ${s.unread}  ·  ✋ ${s.approvals}  ·  aktivitas terakhir $mins menit lalu$idle"
            }
            monitorList.addView(card("${displayName(slot)}\n$detail", dp(88)) { monitorMenu(slot) }, rowParams(88))
        }

        spacer(monitorList, 16)
        monitorList.addView(label("Bangunkan agen", 16f, true))
        monitorList.addView(
            label(
                "Ketuk slot lalu pilih Bangunkan: pesan disalin ke clipboard dan slot dibuka. " +
                    "Kamu tinggal tempel lalu kirim sendiri.", 12f, false, MUTED
            )
        )
        monitorList.addView(card("Batas diam: ${store.idleMinutes} menit") { editIdle() }, rowParams())
        monitorList.addView(card("Template pesan: ${store.wakeTemplate.take(40)}…") { editTemplate() }, rowParams())

        spacer(monitorList, 16)
        monitorList.addView(label("Perangkat", 16f, true))
        val mem = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
        val webview = WebViewCompat.getCurrentWebViewPackage(this)?.versionName ?: "?"
        monitorList.addView(
            label(
                "RAM tersedia ${mem.availMem / 1_048_576} MB dari ${mem.totalMem / 1_048_576} MB" +
                    (if (mem.lowMemory) "  ⚠ RAM menipis" else "") +
                    "\nWebView $webview  ·  multi-profil ${if (multiProfile) "aktif" else "tidak didukung"}",
                13f, false, MUTED
            )
        )
    }

    private fun monitorMenu(slot: Slot) {
        AlertDialog.Builder(this)
            .setTitle(displayName(slot))
            .setItems(arrayOf("Buka slot", "Bangunkan (salin pesan + buka)")) { _, which ->
                when (which) {
                    0 -> openSlot(slot.id)
                    1 -> wakeSlot(slot)
                }
            }
            .show()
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

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(20), dp(16), dp(20))
    }

    private fun label(s: String, size: Float, bold: Boolean, color: Int = FG) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun card(s: String, minHeight: Int = 0, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 15f
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setTextColor(FG)
        setBackgroundColor(CARD)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        if (minHeight > 0) minimumHeight = minHeight
        setOnClickListener { onClick() }
    }

    private fun tabButton(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 15f
        setTextColor(FG)
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { onClick() }
    }

    private fun rowParams(heightDp: Int = 56) =
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(8)
            height = if (heightDp == 56) dp(56) else WRAP_CONTENT
        }

    private fun spacer(parent: LinearLayout, h: Int) =
        parent.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(h)))

    companion object {
        const val ASSET_HOST = "appassets.androidplatform.net"
        const val TALK_URL = "https://$ASSET_HOST/assets/musetalk/index.html"
        val BG = Color.parseColor("#15132B")
        val BAR = Color.parseColor("#1E1B3D")
        val CARD = Color.parseColor("#2A2650")
        val FG = Color.parseColor("#F1EFFF")
        val MUTED = Color.parseColor("#A9A4CC")
        val WARN = Color.parseColor("#FFC46B")
        fun profileName(id: Int) = "slot_$id"
    }
}
