package id.nanda.musehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.Window
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Muse Hub — satu Activity:
 *  - Akun: slot akun Muse (maks. 10), tiap slot WebView berprofil terpisah.
 *  - Monitor: status semua slot, pengingat, riwayat, bangunkan agen.
 *  - Muse Talk: web musetalk-bridge (MIT) terhubung ke Supabase milikmu.
 *  - Pengaturan: latar belakang, hemat RAM, jam sunyi, mode gelap, kunci, cadangan.
 * Pengamatan slot bersifat pasif (baca halaman), tanpa permintaan tambahan ke server,
 * dan tidak ada pesan yang dikirim otomatis: semua kiriman tetap ditempel dan dikirim sendiri.
 */
class MainActivity : FragmentActivity() {

    private lateinit var store: SlotStore
    private lateinit var ui: Ui
    private lateinit var stage: FrameLayout
    private lateinit var home: ScrollView
    private lateinit var homeList: LinearLayout
    private lateinit var monitor: ScrollView
    private lateinit var monitorList: LinearLayout
    private lateinit var settings: ScrollView
    private lateinit var settingsList: LinearLayout
    private lateinit var talkView: WebView
    private lateinit var localTalkView: LinearLayout
    private lateinit var localTalkList: LinearLayout
    private lateinit var localTalkScroll: ScrollView
    private lateinit var talkModeBar: LinearLayout
    private lateinit var tabHome: LinearLayout
    private lateinit var tabMonitor: LinearLayout
    private lateinit var tabTalk: LinearLayout
    private lateinit var broadcastBar: LinearLayout
    private lateinit var broadcastText: TextView
    private lateinit var broadcastNextButton: TextView
    private lateinit var lockOverlay: LinearLayout
    private lateinit var switcherBar: HorizontalScrollView
    private lateinit var switcherRow: LinearLayout
    private lateinit var progressBar: View
    private lateinit var errorOverlay: LinearLayout
    private lateinit var errorMsg: TextView
    private lateinit var snackBar: LinearLayout
    private lateinit var snackText: TextView
    private lateinit var snackAction: TextView
    private var wallpaperHost: FrameLayout? = null
    private var wallpaperPlayer: MediaPlayer? = null
    private var wallpaperGif: AnimatedImageDrawable? = null
    private var wallpaperVideoReady = false

    private val slotViews = mutableMapOf<Int, WebView>()
    private val states = mutableMapOf<Int, SlotState>()
    private val retries = mutableMapOf<Int, Int>()
    private val handler = Handler(Looper.getMainLooper())
    private var current: View? = null
    private var resumed = false
    private var multiProfile = false
    private var unlocked = false
    private var authenticating = false
    private var backgroundAt = 0L
    private var lastSummary = ""
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var notifCallback: ((Boolean) -> Unit)? = null
    private var pendingExportTalk: String? = null
    private var talkUnread = 0
    private var talkConnected = false
    private var monitorFilter: String? = null
    private var homeQuery = ""
    private var logQuery = ""
    private var lastSwitcherActive = -1
    private val pendingDeletes = mutableMapOf<Int, Runnable>()
    private val snackHide = Runnable { snackBar.visibility = View.GONE }

    private val broadcastQueue = mutableListOf<Int>()
    private val broadcastSentIds = mutableSetOf<Int>()
    private var broadcastMessage = ""
    private var broadcastTotal = 0
    private var broadcastUseAuto = false

    private val chainQueue = mutableListOf<Int>()
    private var chainTask = ""
    private var chainLastReply = ""
    private var chainWaitingSlotId = -1
    private var chainTotal = 0
    private var chainActive = false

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

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) writeBackup(uri)
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) readBackup(uri)
        }

    private val wallpaperLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) saveCustomWallpaper(uri)
        }

    private val mediaWallpaperLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) saveCustomMediaWallpaper(uri)
        }

    private val ticker = object : Runnable {
        override fun run() {
            checkIdle()
            checkSleep()
            updateSummary()
            if (current === monitor) renderMonitor()
            handler.postDelayed(this, 60_000)
        }
    }

    // =====================================================================
    // Siklus hidup
    // =====================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SlotStore(this)
        Palette.applyTheme(store.themePreset)
        ui = Ui(this)
        Notifier.createChannel(this)
        multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        window.statusBarColor = Palette.BG
        window.navigationBarColor = Palette.BG

        val frame = FrameLayout(this).apply { setBackgroundColor(Palette.BG) }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        switcherBar = buildSwitcher()
        column.addView(switcherBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        talkModeBar = buildTalkModeBar()
        column.addView(talkModeBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        stage = FrameLayout(this)
        column.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        broadcastBar = buildBroadcastBar()
        column.addView(broadcastBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(ui.dp(12), ui.dp(8), ui.dp(12), 0)
        })
        snackBar = buildSnackBar()
        column.addView(snackBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(ui.dp(12), ui.dp(8), ui.dp(12), 0)
        })
        column.addView(buildNav(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        frame.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        lockOverlay = buildLockOverlay()
        frame.addView(lockOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(frame)

        talkView = createTalkView()
        stage.addView(talkView, full())
        wallpaperHost = buildAnimatedWallpaper()
        wallpaperHost?.let { stage.addView(it, 0, full()) }
        localTalkView = buildLocalTalkView()
        stage.addView(localTalkView, full())
        homeList = ui.column(16, 20)
        home = scroller(homeList)
        stage.addView(home, full())
        monitorList = ui.column(16, 20)
        monitor = scroller(monitorList)
        stage.addView(monitor, full())
        settingsList = ui.column(16, 20)
        settings = scroller(settingsList)
        stage.addView(settings, full())
        progressBar = View(this).apply {
            setBackgroundColor(Palette.BRAND)
            pivotX = 0f
            scaleX = 0f
            visibility = View.GONE
        }
        stage.addView(progressBar, FrameLayout.LayoutParams(MATCH_PARENT, ui.dp(3), Gravity.TOP))
        errorOverlay = buildErrorOverlay()
        stage.addView(errorOverlay, full())
        showHome()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val c = current
                when {
                    lockOverlay.visibility == View.VISIBLE -> moveTaskToBack(true)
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
        if (store.keepAlive) KeepAliveService.start(this)
        Reminders.scheduleAll(this)
        handler.postDelayed(ticker, 60_000)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val away = System.currentTimeMillis() - backgroundAt
        if (store.lockEnabled && !authenticating && (!unlocked || away > 60_000)) lock()
    }

    override fun onStop() {
        super.onStop()
        backgroundAt = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        (current as? WebView)?.let { v -> slotIdOf(v)?.let { states[it]?.unread = 0 } }
        updateWallpaperPlayback()
        updateSummary()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        updateWallpaperPlayback()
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

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            val slots = store.slots().associateBy { it.id }
            slotViews.keys.toList()
                .filter { id -> slots[id]?.priority != true && current !== slotViews[id] }
                .forEach { sleepSlot(it) }
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            sleepOldest()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            wallpaperPlayer?.release()
        } catch (_: Exception) {
        }
        wallpaperPlayer = null
        slotViews.values.forEach { it.destroy() }
        talkView.destroy()
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            intent.action = null
            showView(talkView)
            handler.postDelayed({ insertIntoTalk(text) }, 800)
            return
        }
        val open = intent.getStringExtra(Notifier.EXTRA_OPEN) ?: return
        intent.removeExtra(Notifier.EXTRA_OPEN)
        val id = intent.getIntExtra(Notifier.EXTRA_SLOT, -1)
        val slot = store.slots().firstOrNull { it.id == id }
        when (open) {
            "talk" -> showView(talkView)
            "monitor" -> showMonitor()
            "home" -> showHome()
            "slot" -> if (slot != null) openSlot(slot.id)
            "wake" -> if (slot != null) wakeSlot(slot)
        }
    }

    // =====================================================================
    // Kerangka tampilan
    // =====================================================================

    private fun full() = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)

    private fun isAnimatedWallpaper() =
        store.wallpaperPreset == "custom_video" || store.wallpaperPreset == "custom_gif"

    private fun scroller(list: LinearLayout) = ScrollView(this).apply {
        if (isAnimatedWallpaper()) setBackgroundColor(Color.TRANSPARENT)
        else background = ui.wallpaperBackground(store.wallpaperPreset)
        addView(list)
    }

    private fun buildNav(): View {
        val nav = ui.row().apply {
            background = ui.rounded(Palette.SURFACE_2, 99, Palette.BORDER)
            setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6))
        }
        tabHome = navItem("👥", "Akun") { showHome() }
        tabMonitor = navItem("📊", "Monitor") { showMonitor() }
        tabTalk = navItem("💬", "Convo") { showTalk() }
        for (t in listOf(tabHome, tabMonitor, tabTalk)) nav.addView(t, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        return FrameLayout(this).apply {
            setBackgroundColor(Palette.BG)
            setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(14))
            addView(nav)
        }
    }

    private fun navItem(icon: String, label: String, onClick: () -> Unit) = ui.column(0, 8).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        val badge = ui.text("", 10f, Palette.ON_BADGE, bold = true).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(Palette.BADGE, 99)
            setPadding(ui.dp(5), ui.dp(2), ui.dp(5), ui.dp(2))
            visibility = View.GONE
        }
        tag = badge
        val frame = FrameLayout(this@MainActivity).apply {
            setPadding(ui.dp(10), 0, ui.dp(10), 0)
            addView(ui.text(icon, 18f).apply { gravity = Gravity.CENTER })
            addView(badge, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END))
        }
        addView(frame)
        addView(ui.text(label, 11.5f, Palette.TEXT_2, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(4), 0, 0)
        })
        ui.ripple(this, 99)
        setOnClickListener { onClick() }
    }

    private fun setTab(tab: LinearLayout, active: Boolean) {
        tab.background = if (active) ui.rounded(Palette.BRAND_SOFT, 99) else null
        tab.getChildAt(0).alpha = if (active) 1f else 0.6f
        (tab.getChildAt(1) as TextView).setTextColor(if (active) Palette.BRAND_TEXT else Palette.TEXT_2)
    }

    private fun buildBroadcastBar(): LinearLayout {
        val bar = ui.row().apply {
            background = ui.rounded(Palette.SURFACE_3, 20, Palette.BRAND_BORDER)
            setPadding(ui.dp(14), ui.dp(10), ui.dp(10), ui.dp(10))
            visibility = View.GONE
        }
        broadcastText = ui.text("", 12.5f, Palette.TEXT, lines = 3)
        bar.addView(broadcastText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        broadcastNextButton = ui.smallButton("Berikutnya ›") {
            if (chainActive) confirmNextChainStep() else broadcastNext()
        }
        bar.addView(broadcastNextButton)
        bar.addView(ui.hgap(6))
        bar.addView(ui.text("✕", 18f, Palette.MUTED).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(4), ui.dp(4))
            setOnClickListener { if (chainActive) stopChain() else endBroadcast() }
        })
        return bar
    }

    private fun buildLockOverlay() = ui.column(32, 0).apply {
        setBackgroundColor(Palette.BG)
        gravity = Gravity.CENTER
        isClickable = true
        visibility = View.GONE
        addView(ui.mascot(88))
        addView(ui.headline("a-Muse-ment terkunci", 24f, Palette.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(20), 0, ui.dp(8))
        })
        addView(ui.text("Gunakan sidik jari atau PIN HP untuk membuka.", 13.5f, Palette.TEXT_2).apply {
            gravity = Gravity.CENTER
        })
        addView(ui.primaryButton("Buka kunci") { authenticate() }, ui.lp(28))
    }

    private fun header(title: String, subtitle: String) = ui.column(4, 4).apply {
        addView(ui.headline(title, 26f, Palette.TEXT))
        addView(ui.text(subtitle, 12.5f, Palette.TEXT_2).apply { setPadding(0, ui.dp(4), 0, 0) })
    }

    // =====================================================================
    // Navigasi
    // =====================================================================

    private fun showView(v: View) {
        val prev = current
        if (prev !== v) {
            prev?.clearFocus()
            (prev as? WebView)?.let { p -> slotIdOf(p)?.let { states[it]?.lastOpened = System.currentTimeMillis() } }
        }
        for (i in 0 until stage.childCount) {
            val child = stage.getChildAt(i)
            if (child === progressBar || child === errorOverlay) continue
            if (child === wallpaperHost) {
                child.visibility = if (v !is WebView) View.VISIBLE else View.GONE
                continue
            }
            child.visibility = if (child === v) View.VISIBLE else View.GONE
        }
        v.bringToFront()
        stage.requestLayout()
        stage.invalidate()
        current = v
        updateWallpaperPlayback()
        if (v is WebView) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }
            v.requestFocus()
            slotIdOf(v)?.let { id ->
                states[id]?.apply {
                    unread = 0
                    lastOpened = System.currentTimeMillis()
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            slotViews.values.forEach { wv ->
                if (wv !== v) wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true)
            }
        }
        setTab(tabHome, v !== monitor && v !== talkView && v !== localTalkView)
        setTab(tabMonitor, v === monitor)
        setTab(tabTalk, v === talkView || v === localTalkView)
        if (v === talkView || v === localTalkView) talkUnread = 0
        raiseOverlays()
        updateChrome()
        updateSummary()
    }

    private fun showTalk() {
        if (store.talkMode == "local") {
            renderLocalTalk()
            showView(localTalkView)
        } else {
            showView(talkView)
        }
    }

    private fun showHome() {
        checkTalkConnected()
        renderHome()
        showView(home)
    }

    private fun showMonitor() {
        renderMonitor()
        showView(monitor)
    }

    private fun showSettings() {
        renderSettings()
        showView(settings)
    }

    private fun refreshLists() {
        when {
            current === home -> renderHome()
            current === monitor -> renderMonitor()
            current === settings -> renderSettings()
        }
        updateChrome()
        updateSummary()
    }

    private fun isViewing(id: Int) = resumed && current != null && current === slotViews[id]

    private fun slotIdOf(v: View): Int? = slotViews.entries.firstOrNull { it.value === v }?.key

    private fun agentName(slot: Slot) = store.detectedName(slot.id).ifEmpty { slot.name }

    private fun displayName(slot: Slot): String {
        val detected = store.detectedName(slot.id)
        return if (detected.isNotEmpty()) "${slot.name} · $detected" else slot.name
    }

    private fun slotName(id: Int) = store.slots().firstOrNull { it.id == id }?.let { displayName(it) } ?: "Akun terhapus"

    private fun isIdle(s: SlotState) =
        !s.sleeping && System.currentTimeMillis() - s.lastActivity >= store.idleMinutes * 60_000L

    private fun ago(time: Long): String {
        val mins = (System.currentTimeMillis() - time) / 60_000
        return when {
            mins < 1 -> "baru saja"
            mins < 60 -> "$mins menit lalu"
            else -> "${mins / 60} jam ${mins % 60} menit lalu"
        }
    }

    private fun clock(minutesOfDay: Int) = String.format(Locale.US, "%02d:%02d", minutesOfDay / 60, minutesOfDay % 60)

    private fun stamp(time: Long): String {
        val then = Calendar.getInstance().apply { timeInMillis = time }
        val now = Calendar.getInstance()
        val sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        return SimpleDateFormat(if (sameDay) "HH:mm" else "dd/MM HH:mm", Locale.getDefault()).format(Date(time))
    }

    // =====================================================================
    // Kartu akun
    // =====================================================================

    /** detailed = versi Monitor (status VM, aktivitas, tombol Bangunkan). */
    private fun slotCard(slot: Slot, detailed: Boolean): View {
        val s = states[slot.id]
        val alive = slotViews.containsKey(slot.id)
        val detected = store.detectedName(slot.id)
        val border = when {
            s != null && s.expired -> Palette.ERROR_BORDER
            slot.priority || slot.pinned -> Palette.BRAND_BORDER
            else -> Palette.BORDER
        }
        val card = ui.card(border) { openSlot(slot.id) }
        card.setOnLongClickListener { slotMenu(slot); true }

        val top = ui.row()
        top.addView(ui.avatar(detected.ifEmpty { slot.name }, if (slot.color >= 0) slot.color else slot.id, pack = store.avatarPack))
        val col = ui.column(12, 0)
        col.addView(ui.text((if (slot.pinned) "📌 " else "") + slot.name, 16f, Palette.TEXT, bold = true, lines = 1))
        val sub = when {
            detected.isNotEmpty() -> detected
            s == null -> "Ketuk untuk membuka dan login"
            else -> "Memuat akun…"
        }
        col.addView(ui.text(sub, 12.5f, Palette.TEXT_2, lines = 1).apply { setPadding(0, ui.dp(3), 0, 0) })
        top.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (detailed && s != null) {
            top.addView(ui.smallButton("Bangunkan") { wakeSlot(slot) })
            top.addView(ui.hgap(6))
        }
        top.addView(ui.moreButton { slotMenu(slot) })
        card.addView(top)

        val chips = ui.row()
        fun chip(v: TextView) {
            if (chips.childCount > 0) chips.addView(ui.hgap(6))
            chips.addView(v)
        }
        when {
            s == null -> chip(ui.chip("Belum dibuka", Palette.TEXT_2, Palette.NEUTRAL_SOFT))
            s.sleeping || !alive -> chip(ui.chip("😴 Tidur", Palette.TEXT_2, Palette.NEUTRAL_SOFT))
            s.expired -> chip(ui.chip("Sesi habis", Palette.DANGER, Palette.DANGER_SOFT))
            else -> chip(ui.chip("● Aktif", Palette.OK, Palette.OK_SOFT))
        }
        if (slot.priority) chip(ui.chip("⭐ Prioritas", Palette.BRAND_TEXT, Palette.BRAND_SOFT, Palette.BRAND_BORDER))
        if (s != null && alive) {
            if (s.unread > 0) chip(ui.chip("💬 ${s.unread}", Palette.BRAND_TEXT, Palette.BRAND_SOFT))
            if (s.approvals > 0) chip(ui.chip("✋ ${s.approvals}", Palette.WARN, Palette.WARN_SOFT))
            if (isIdle(s)) chip(ui.chip("💤 Diam", Palette.WARN, Palette.WARN_SOFT))
        }
        card.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, ui.dp(12), 0, 0)
            addView(chips)
        })

        if (slot.note.isNotEmpty()) {
            card.addView(ui.text("📝 ${slot.note}", 12.5f, Palette.MUTED, lines = 2).apply {
                setPadding(0, ui.dp(10), 0, 0)
            })
        }

        if (detailed && s != null) {
            val vm = when {
                s.sleeping || !alive -> "Ditidurkan untuk hemat RAM, tidak dipantau"
                s.expired -> "Sesi habis, buka slot untuk login ulang"
                s.vmState.isNotEmpty() -> "VM ${s.vmState}" + if (s.vmName.isNotEmpty()) " · ${s.vmName}" else ""
                else -> "Status VM belum terbaca"
            }
            card.addView(ui.mono(vm, 11.5f, Palette.TEXT_2, lines = 2).apply { setPadding(0, ui.dp(10), 0, 0) })
            card.addView(
                ui.text("Aktivitas terakhir ${ago(s.lastActivity)}", 12f, Palette.MUTED)
                    .apply { setPadding(0, ui.dp(4), 0, 0) }
            )
            if (alive && s.approvals > 0) {
                if (s.approvalPreview.isNotEmpty()) {
                    card.addView(
                        ui.text("✋ ${s.approvalPreview}", 12f, Palette.WARN, lines = 2)
                            .apply { setPadding(0, ui.dp(8), 0, 0) }
                    )
                }
                val apprRow = ui.row().apply { setPadding(0, ui.dp(10), 0, 0) }
                apprRow.addView(ui.pillButton("✓ Setuju", Palette.OK, Palette.OK_SOFT) { respondApproval(slot, true) })
                apprRow.addView(ui.hgap(8))
                apprRow.addView(ui.pillButton("✕ Tolak", Palette.DANGER, Palette.DANGER_SOFT) { respondApproval(slot, false) })
                card.addView(apprRow)
            }
        }
        return card
    }

    // =====================================================================
    // Halaman Akun
    // =====================================================================

    private fun renderHome() {
        homeList.removeAllViews()
        val slots = store.sortedSlots()
        val sleeping = states.count { (id, s) -> s.sleeping && !slotViews.containsKey(id) }
        val hero = ui.row().apply { setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) }
        hero.addView(ui.mascot(44))
        val heroText = ui.column(12, 0)
        heroText.addView(ui.headline("a-Muse-ment", 26f, Palette.TEXT))
        heroText.addView(
            ui.text(
                "${slots.size} akun · ${slotViews.size} aktif" + if (sleeping > 0) " · $sleeping tidur" else "",
                12.5f, Palette.TEXT_2
            ).apply { setPadding(0, ui.dp(2), 0, 0) }
        )
        hero.addView(heroText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        homeList.addView(hero)
        if (!multiProfile) {
            homeList.addView(
                ui.banner(
                    "WebView di HP ini belum mendukung multi-profil, jadi semua slot berbagi login. " +
                        "Perbarui \"Android System WebView\" di Play Store.", Palette.WARN, Palette.WARN_SOFT
                ), ui.lp(14)
            )
        }

        val actions = ui.row()
        actions.addView(ui.smallButton("📣 Kirim ke beberapa") { startBroadcast() })
        actions.addView(ui.hgap(8))
        actions.addView(ui.smallButton("⚙ Pengaturan") { showSettings() })
        actions.addView(ui.hgap(8))
        actions.addView(
            ui.smallButton(if (homeQuery.isEmpty()) "🔍 Cari" else "🔍 \"$homeQuery\" ✕") {
                if (homeQuery.isNotEmpty()) {
                    homeQuery = ""
                    renderHome()
                } else {
                    prompt("Cari akun, agen, grup, atau catatan", "", allowEmpty = true) { q ->
                        homeQuery = q.trim()
                        renderHome()
                    }
                }
            }
        )
        homeList.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions)
        }, ui.lpWrap(14))
        addOnboarding()

        val filteredSlots = if (homeQuery.isEmpty()) {
            slots
        } else {
            val q = homeQuery.lowercase(Locale.getDefault())
            slots.filter { slot ->
                slot.name.lowercase(Locale.getDefault()).contains(q) ||
                    store.detectedName(slot.id).lowercase(Locale.getDefault()).contains(q) ||
                    slot.group.lowercase(Locale.getDefault()).contains(q) ||
                    slot.note.lowercase(Locale.getDefault()).contains(q)
            }
        }

        if (filteredSlots.isEmpty()) {
            homeList.addView(ui.section("Akun Muse"))
            homeList.addView(ui.card().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(ui.mascot(64))
                addView(ui.text(if (homeQuery.isEmpty()) "Belum ada akun" else "Tidak ada akun yang cocok", 16f, Palette.TEXT, bold = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, ui.dp(12), 0, 0)
                })
                addView(
                    ui.text(
                        if (homeQuery.isEmpty()) "Tambahkan slot pertama lalu login ke Muse di dalamnya. Setiap slot punya login sendiri."
                        else "Coba kata kunci lain atau ketuk tombol pencarian di atas untuk menghapus filter.",
                        12.5f, Palette.TEXT_2
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, ui.dp(6), 0, 0)
                    }
                )
            })
        } else {
            val groups = filteredSlots.groupBy { it.group.trim() }
            val keys = groups.keys.sortedBy { it.isEmpty() }
            val hasGroups = keys.any { it.isNotEmpty() }
            for (k in keys) {
                homeList.addView(ui.section(if (!hasGroups) "Akun Muse" else k.ifEmpty { "Lainnya" }))
                groups.getValue(k).forEachIndexed { i, slot ->
                    homeList.addView(slotCard(slot, false), ui.lp(if (i == 0) 0 else 10))
                }
            }
        }

        if (slots.size < SlotStore.MAX) {
            homeList.addView(ui.primaryButton("＋  Tambah akun") { addSlot() }, ui.lp(16))
        } else {
            homeList.addView(ui.text("Sudah mencapai batas 10 slot.", 12.5f, Palette.MUTED).apply {
                setPadding(ui.dp(4), ui.dp(14), 0, 0)
            })
        }
        homeList.addView(
            ui.text(
                "Ketuk ⋮ di kartu (atau tekan lama) untuk catatan, sematkan, prioritas, grup, warna, urutan, atau hapus.",
                12f, Palette.MUTED
            ).apply { setPadding(ui.dp(4), ui.dp(14), 0, ui.dp(8)) }
        )
    }

    // =====================================================================
    // Halaman Monitor
    // =====================================================================

    private fun renderMonitor() {
        monitorList.removeAllViews()
        val slots = store.sortedSlots()
        val active = states.filterKeys { slotViews.containsKey(it) }.values
        val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        monitorList.addView(header("Monitor", "Diperbarui pukul $now"))

        fun tiles(a: View, b: View) = ui.row().apply {
            addView(a, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(ui.hgap(10))
            addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        fun tile(key: String, value: String, caption: String, accent: Int) =
            ui.statTile(value, caption, accent, monitorFilter == key) {
                monitorFilter = if (monitorFilter == key) null else key
                renderMonitor()
            }
        monitorList.addView(
            tiles(
                tile("active", "${active.size}/${slots.size}", "Slot aktif", Palette.OK_ACCENT),
                tile("unread", "${active.sumOf { it.unread }}", "Pesan masuk", Palette.BRAND_TEXT)
            ), ui.lp(18)
        )
        monitorList.addView(
            tiles(
                tile("approval", "${active.sumOf { it.approvals }}", "Approval tertunda", Palette.WARN_ACCENT),
                tile("idle", "${active.count { isIdle(it) }}", "Agen diam", Palette.WARN)
            ), ui.lp(10)
        )
        val expired = active.count { it.expired }
        if (expired > 0) {
            monitorList.addView(
                ui.banner("$expired akun sesinya habis. Buka slotnya untuk login ulang.", Palette.DANGER, Palette.DANGER_SOFT),
                ui.lp(10)
            )
        }
        monitorList.addView(ui.smallButton("📣 Kirim ke beberapa agen") { startBroadcast() }, ui.lpWrap(14))

        val filter = monitorFilter
        if (filter == null) {
            val attention = slots.filter { needsAttention(it.id) }
            if (attention.isNotEmpty()) {
                monitorList.addView(ui.section("Perlu perhatian · ${attention.size}"))
                attention.forEachIndexed { i, slot -> monitorList.addView(slotCard(slot, true), ui.lp(if (i == 0) 0 else 10)) }
            } else if (slotViews.isNotEmpty()) {
                monitorList.addView(
                    ui.banner("Semua tenang. Tidak ada yang butuh perhatian ✓", Palette.OK, Palette.OK_SOFT), ui.lp(14)
                )
            }
            val rest = slots.filter { it !in attention }
            if (slots.isEmpty()) {
                monitorList.addView(ui.section("Agen"))
                monitorList.addView(ui.text("Belum ada akun.", 13f, Palette.MUTED))
            } else if (rest.isNotEmpty()) {
                monitorList.addView(ui.section(if (attention.isEmpty()) "Agen" else "Agen lainnya"))
                rest.forEachIndexed { i, slot -> monitorList.addView(slotCard(slot, true), ui.lp(if (i == 0) 0 else 10)) }
            }
        } else {
            val label = when (filter) {
                "active" -> "Slot aktif"
                "unread" -> "Pesan masuk"
                "approval" -> "Approval tertunda"
                else -> "Agen diam"
            }
            val list = slots.filter { matchesFilter(it.id, filter) }
            monitorList.addView(ui.section("Agen · $label"))
            monitorList.addView(ui.smallButton("Hapus filter ✕") { monitorFilter = null; renderMonitor() }, ui.lpWrap(0))
            if (list.isEmpty()) {
                monitorList.addView(ui.text("Tidak ada agen untuk filter ini.", 13f, Palette.MUTED).apply {
                    setPadding(ui.dp(4), ui.dp(12), 0, 0)
                })
            }
            list.forEachIndexed { i, slot -> monitorList.addView(slotCard(slot, true), ui.lp(if (i == 0) 12 else 10)) }
        }

        // Pengingat
        monitorList.addView(ui.section("Pengingat harian"))
        val reminders = store.reminders()
        if (reminders.isEmpty()) {
            monitorList.addView(
                ui.text("Belum ada pengingat. Contoh: setiap 08.00 ingatkan untuk membangunkan agen.", 12.5f, Palette.MUTED)
                    .apply { setPadding(ui.dp(4), 0, 0, 0) }
            )
        }
        reminders.forEachIndexed { i, r ->
            monitorList.addView(
                ui.settingRow("⏰ ${clock(r.hour * 60 + r.minute)} setiap hari", "Bangunkan ${slotName(r.slotId)} · ketuk untuk menghapus") {
                    confirmRemoveReminder(r)
                }, ui.lp(if (i == 0) 0 else 10)
            )
        }
        monitorList.addView(ui.smallButton("＋ Tambah pengingat") { addReminder() }, ui.lpWrap(12))

        // Pemakaian & Grafik 7 Hari
        val week = store.last7DaysActivity()
        val weekTotal = week.sumOf { it.second }
        monitorList.addView(ui.section("Pemakaian & aktivitas 7 hari"))
        monitorList.addView(
            ui.text("Total $weekTotal aktivitas tercatat dalam 7 hari terakhir (${store.logs().size} log tersimpan).", 12.5f, Palette.TEXT_2)
                .apply { setPadding(ui.dp(4), 0, 0, ui.dp(10)) }
        )
        monitorList.addView(ui.activityChart(week), ui.lp())

        val slotCounts = store.slotActivityCounts()
        val usageItems = slots.mapNotNull { slot ->
            val c = slotCounts[slot.id] ?: 0
            if (c > 0) displayName(slot) to c else null
        }.sortedByDescending { it.second }
        if (usageItems.isNotEmpty()) {
            monitorList.addView(ui.slotUsageCard(usageItems), ui.lp(10))
        }

        // Riwayat
        monitorList.addView(ui.section("Riwayat aktivitas"))
        val logs = store.logs().takeLast(10).reversed()
        if (logs.isEmpty()) {
            monitorList.addView(ui.text("Belum ada aktivitas tercatat.", 12.5f, Palette.MUTED).apply { setPadding(ui.dp(4), 0, 0, 0) })
        } else {
            monitorList.addView(ui.card().apply {
                logs.forEachIndexed { i, e ->
                    addView(ui.text("${stamp(e.time)}  ·  ${slotName(e.slotId)}\n${e.text}", 12.5f, Palette.TEXT_2, lines = 3).apply {
                        setPadding(0, if (i == 0) 0 else ui.dp(10), 0, 0)
                    })
                }
            })
            val row = ui.row()
            row.addView(ui.smallButton("Lihat semua") { showAllLogs() })
            row.addView(ui.hgap(8))
            row.addView(ui.smallButton("🔍 Cari log") {
                prompt("Cari di riwayat aktivitas", logQuery, allowEmpty = true) { q ->
                    logQuery = q.trim()
                    showAllLogs(logQuery)
                }
            })
            row.addView(ui.hgap(8))
            row.addView(ui.smallButton("Hapus riwayat") {
                val old = store.logs()
                store.clearLogs()
                renderMonitor()
                snack("Riwayat dihapus", "URUNGKAN") { store.setLogs(old); renderMonitor() }
            })
            monitorList.addView(row, ui.lpWrap(12))
        }

        // Bangunkan
        monitorList.addView(ui.section("Bangunkan agen"))
        monitorList.addView(
            ui.text(
                "Tombol Bangunkan menyalin pesan ke clipboard lalu membuka slotnya. Kamu tinggal tempel dan kirim.",
                12.5f, Palette.MUTED
            ).apply { setPadding(ui.dp(4), 0, 0, ui.dp(10)) }
        )
        monitorList.addView(ui.settingRow("Batas diam", "${store.idleMinutes} menit tanpa aktivitas") { editIdle() }, ui.lp())
        monitorList.addView(
            ui.settingRow("Template pesan", "${store.templates().size} template · ketuk untuk mengatur") { manageTemplates() },
            ui.lp(10)
        )

        // Perangkat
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

    private fun showAllLogs(query: String = "") {
        val q = query.trim().lowercase(Locale.getDefault())
        val items = store.logs().reversed().filter {
            q.isEmpty() || slotName(it.slotId).lowercase(Locale.getDefault()).contains(q) ||
                it.text.lowercase(Locale.getDefault()).contains(q)
        }
        val text = items.joinToString("\n\n") { "${stamp(it.time)} · ${slotName(it.slotId)}\n${it.text}" }
        AlertDialog.Builder(this)
            .setTitle(if (q.isEmpty()) "Riwayat aktivitas" else "Riwayat · \"$query\"")
            .setMessage(text.ifEmpty { if (q.isEmpty()) "Belum ada aktivitas." else "Tidak ada riwayat yang cocok." })
            .setPositiveButton("Tutup", null)
            .show()
    }

    // =====================================================================
    // Halaman Pengaturan
    // =====================================================================

    private fun renderSettings() {
        settingsList.removeAllViews()
        val top = ui.row().apply { setPadding(0, ui.dp(4), 0, ui.dp(4)) }
        top.addView(ui.text("←", 18f, Palette.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(Palette.SURFACE, 99, Palette.BORDER)
            layoutParams = LinearLayout.LayoutParams(ui.dp(38), ui.dp(38))
            ui.ripple(this, 99)
            setOnClickListener { showHome() }
        })
        top.addView(header("Pengaturan", "Atur cara a-Muse-ment bekerja").apply {
            setPadding(ui.dp(12), 0, 0, 0)
        })
        settingsList.addView(top)

        settingsList.addView(ui.section("Umum"))
        settingsList.addView(ui.settingRow("Alamat Muse", store.museUrl) { editMuseUrl() }, ui.lp())

        settingsList.addView(ui.section("Latar belakang"))
        settingsList.addView(
            ui.toggleRow(
                "Jaga aplikasi tetap hidup",
                "Notifikasi kecil permanen supaya Android tidak menutup a-Muse-ment dan notifikasi tetap jalan.",
                store.keepAlive
            ) { on ->
                store.keepAlive = on
                if (on) KeepAliveService.start(this) else KeepAliveService.stop(this)
            }, ui.lp()
        )
        settingsList.addView(
            ui.settingRow(
                "Hemat RAM",
                if (store.sleepMinutes == 0) "Mati · slot hanya ditidurkan otomatis saat RAM menipis"
                else "Tidurkan slot setelah ${store.sleepMinutes} menit tidak dibuka (kecuali prioritas)"
            ) { editSleep() }, ui.lp(10)
        )

        settingsList.addView(ui.section("Notifikasi"))
        settingsList.addView(
            ui.toggleRow(
                "Jam sunyi",
                "Notifikasi tetap muncul, tapi tanpa suara dan getar di jam yang ditentukan.",
                store.quietEnabled
            ) { on ->
                store.quietEnabled = on
                renderSettings()
            }, ui.lp()
        )
        if (store.quietEnabled) {
            settingsList.addView(ui.settingRow("Mulai", clock(store.quietStart)) {
                pickTime(store.quietStart) { store.quietStart = it; renderSettings() }
            }, ui.lp(10))
            settingsList.addView(ui.settingRow("Selesai", clock(store.quietEnd)) {
                pickTime(store.quietEnd) { store.quietEnd = it; renderSettings() }
            }, ui.lp(10))
        }

        settingsList.addView(ui.section("Tampilan"))
        val themeLabel = when (store.themePreset) {
            "violet" -> "Violet Nocturne"
            "crimson" -> "Crimson Obsidian"
            "aurora" -> "Aurora Slate"
            else -> "Moss Sage (Stitch)"
        }
        val wallLabel = when (store.wallpaperPreset) {
            "mist" -> "Kabut Lembut"
            "forest" -> "Rimba Gelap"
            "ember" -> "Bara Hangat"
            "aurora" -> "Aurora Malam"
            "custom" -> "Gambar Galeri"
            "custom_gif" -> "GIF Galeri"
            "custom_video" -> "Video Galeri"
            else -> "Polos"
        }
        val avatarLabel = when (store.avatarPack) {
            "bot" -> "Ikon Agen (🤖)"
            "plush" -> "Maskot Alam (🐸)"
            "geo" -> "Geometris (◆)"
            else -> "Inisial Huruf"
        }
        settingsList.addView(ui.settingRow("Tema aplikasi", themeLabel) { editTheme() }, ui.lp())
        settingsList.addView(ui.settingRow("Wallpaper latar", wallLabel) { editWallpaper() }, ui.lp(10))
        settingsList.addView(ui.settingRow("Gaya avatar", avatarLabel) { editAvatarPack() }, ui.lp(10))
        settingsList.addView(
            ui.toggleRow("Mode gelap paksa", "Gelapkan halaman Muse yang tampil terang.", store.forceDark) { on ->
                store.forceDark = on
                slotViews.values.forEach { applyDark(it) }
            }, ui.lp(10)
        )

        settingsList.addView(ui.section("Keamanan & Izin"))
        settingsList.addView(
            ui.toggleRow(
                "Konfirmasi sebelum Setuju/Tolak",
                "Tampilkan dialog konfirmasi saat menanggapi kartu approval dari Monitor.",
                store.confirmApproval
            ) { on -> store.confirmApproval = on }, ui.lp()
        )
        settingsList.addView(
            ui.toggleRow(
                "Kunci aplikasi",
                "Minta sidik jari atau PIN HP saat membuka a-Muse-ment setelah ditinggal lebih dari 1 menit.",
                store.lockEnabled
            ) { on ->
                if (on && !canLock()) {
                    toast("Atur dulu kunci layar atau sidik jari di pengaturan HP")
                    renderSettings()
                } else {
                    store.lockEnabled = on
                    unlocked = true
                }
            }, ui.lp(10)
        )

        settingsList.addView(ui.section("Cadangan"))
        settingsList.addView(
            ui.settingRow("Cadangkan pengaturan", "Slot, catatan, template, pengingat, dan koneksi Convo. Login tidak ikut.") {
                startExport()
            }, ui.lp()
        )
        settingsList.addView(
            ui.settingRow("Pulihkan pengaturan", "Muat dari file cadangan a-Muse-ment") {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }, ui.lp(10)
        )
        settingsList.addView(
            ui.banner(
                "File cadangan berisi kunci Supabase. Simpan baik-baik dan jangan dibagikan.",
                Palette.WARN, Palette.WARN_SOFT
            ), ui.lp(10)
        )

        settingsList.addView(ui.section("Lainnya"))
        settingsList.addView(
            ui.settingRow("Keluar sepenuhnya", "Hentikan layanan latar dan tutup semua slot") { quitApp() },
            ui.lp()
        )
        settingsList.addView(ui.gap(8))
    }

    private fun editMuseUrl() {
        prompt("Alamat Muse", store.museUrl, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) { url ->
            store.museUrl = if (url.startsWith("http")) url else "https://$url"
            refreshLists()
            toast("Berlaku untuk slot yang dibuka berikutnya")
        }
    }

    private fun editSleep() {
        prompt("Tidurkan slot setelah (menit, 0 = mati)", store.sleepMinutes.toString(), InputType.TYPE_CLASS_NUMBER) { v ->
            val n = v.toIntOrNull() ?: return@prompt
            store.sleepMinutes = when {
                n <= 0 -> 0
                n < 5 -> 5
                else -> n.coerceAtMost(1440)
            }
            refreshLists()
        }
    }

    private fun editIdle() {
        prompt("Batas diam (menit)", store.idleMinutes.toString(), InputType.TYPE_CLASS_NUMBER) { v ->
            store.idleMinutes = v.toIntOrNull()?.coerceIn(5, 1440) ?: store.idleMinutes
            states.values.forEach { it.idleNotified = false }
            refreshLists()
        }
    }

    private fun pickTime(minutesOfDay: Int, onPick: (Int) -> Unit) {
        TimePickerDialog(this, { _, h, m -> onPick(h * 60 + m) }, minutesOfDay / 60, minutesOfDay % 60, true).show()
    }

    private fun applyDark(wv: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, store.forceDark)
        }
    }

    private fun quitApp() {
        KeepAliveService.stop(this)
        finishAndRemoveTask()
    }

    // =====================================================================
    // Kunci aplikasi
    // =====================================================================

    private val authenticators =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    private fun canLock() =
        BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    private fun lock() {
        unlocked = false
        lockOverlay.visibility = View.VISIBLE
        lockOverlay.bringToFront()
        updateWallpaperPlayback()
        authenticate()
    }

    private fun unlock() {
        unlocked = true
        authenticating = false
        lockOverlay.visibility = View.GONE
        updateWallpaperPlayback()
    }

    private fun authenticate() {
        if (!canLock()) {
            unlock()
            toast("Kunci layar HP belum diatur, kunci aplikasi dilewati")
            return
        }
        authenticating = true
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlock()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authenticating = false
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Buka a-Muse-ment")
                .setSubtitle("Gunakan sidik jari atau PIN HP")
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }

    // =====================================================================
    // Cadangan
    // =====================================================================

    private fun startExport() {
        talkView.evaluateJavascript("localStorage.getItem('musetalk-bridge-config')") { r ->
            pendingExportTalk = if (r == null || r == "null") null else try {
                JSONArray("[$r]").getString(0)
            } catch (_: Exception) {
                null
            }
            exportLauncher.launch("a-Muse-ment-cadangan.json")
        }
    }

    private fun writeBackup(uri: Uri) {
        try {
            val json = JSONObject().put("app", "a-Muse-ment").put("version", 1).put("prefs", store.exportJson())
            pendingExportTalk?.let { json.put("talk", it) }
            contentResolver.openOutputStream(uri)?.use { it.write(json.toString(2).toByteArray()) }
            toast("Cadangan tersimpan")
        } catch (_: Exception) {
            toast("Gagal menyimpan cadangan")
        }
    }

    private fun readBackup(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
            val json = JSONObject(text)
            val appTag = json.optString("app")
            if (appTag != "a-Muse-ment" && appTag != "muse-hub") {
                toast("Ini bukan file cadangan a-Muse-ment")
                return
            }
            store.reminders().forEach { Reminders.cancel(this, it.id) }
            store.importJson(json.getJSONObject("prefs"))
            Reminders.scheduleAll(this)
            val talk = json.optString("talk", "")
            val done = {
                toast("Pengaturan dipulihkan")
                recreate()
            }
            if (talk.isNotEmpty()) {
                talkView.evaluateJavascript(
                    "localStorage.setItem('musetalk-bridge-config'," + JSONObject.quote(talk) + ")"
                ) { done() }
            } else {
                done()
            }
        } catch (_: Exception) {
            toast("File cadangan tidak bisa dibaca")
        }
    }

    // =====================================================================
    // Template, bangunkan, dan kirim ke beberapa agen
    // =====================================================================

    private fun copyToClipboard(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("a-Muse-ment", text))
    }

    private fun pickTemplate(title: String, onPick: (String) -> Unit) {
        val list = store.templates()
        if (list.size == 1) {
            onPick(list[0])
            return
        }
        showSheet(title, listOf("Template" to list.map { tpl -> SheetItem(tpl.take(80)) { onPick(tpl) } }))
    }

    private fun manageTemplates() {
        val list = store.templates()
        val items = list.mapIndexed { i, tpl -> SheetItem(tpl.take(80)) { templateMenu(i) } } +
            SheetItem("＋ Tambah template") {
                prompt("Template baru ({nama} = nama agen)", "", InputType.TYPE_CLASS_TEXT, false) { v ->
                    store.saveTemplates(list + v)
                    refreshLists()
                }
            }
        showSheet("Template pesan", listOf("Ketuk untuk mengubah atau menghapus" to items))
    }

    private fun templateMenu(index: Int) {
        val list = store.templates()
        val items = mutableListOf(
            SheetItem("Ubah") {
                prompt("Ubah template", list[index], InputType.TYPE_CLASS_TEXT, false) { v ->
                    store.saveTemplates(list.toMutableList().also { it[index] = v })
                    refreshLists()
                }
            }
        )
        if (list.size > 1) {
            items += SheetItem("Hapus", danger = true) {
                store.saveTemplates(list.filterIndexed { j, _ -> j != index })
                refreshLists()
                snack("Template dihapus", "URUNGKAN") {
                    store.saveTemplates(list)
                    refreshLists()
                }
            }
        }
        showSheet("Template ${index + 1}", listOf(list[index].take(120) to items))
    }

    private fun wakeSlot(slot: Slot) {
        pickTemplate("Pesan untuk ${agentName(slot)}") { template ->
            copyToClipboard(template.replace("{nama}", agentName(slot)))
            store.addLog(slot.id, "Dibangunkan (pesan disalin)")
            toast("Pesan disalin. Tempel di kolom chat lalu kirim.")
            openSlot(slot.id)
        }
    }

    private fun startBroadcast() {
        if (store.slots().isEmpty()) {
            toast("Belum ada akun")
            return
        }
        val list = store.templates()
        val items = list.map { tpl -> SheetItem(tpl.take(80)) { chooseTargets(tpl) } } +
            SheetItem("✏ Tulis pesan sendiri…") {
                prompt("Pesan ({nama} = nama agen)", "", InputType.TYPE_CLASS_TEXT, false) { chooseTargets(it) }
            }
        showSheet("Pesan yang akan dikirim", listOf("Pilih pesan" to items))
    }

    private fun chooseTargets(message: String) {
        val slots = store.sortedSlots()
        val checked = BooleanArray(slots.size) { true }
        AlertDialog.Builder(this)
            .setTitle("Kirim ke akun mana?")
            .setMultiChoiceItems(slots.map { displayName(it) }.toTypedArray(), checked) { _, w, isChecked ->
                checked[w] = isChecked
            }
            .setPositiveButton("Mulai") { _, _ ->
                val ids = slots.filterIndexed { i, _ -> checked[i] }.map { it.id }.distinct()
                if (ids.isNotEmpty()) {
                    showSheet(
                        "Cara kirim (${ids.size} akun)",
                        listOf(
                            "Pilih mode kirim (anti-dobel aktif)" to listOf(
                                SheetItem("Manual (salin ke clipboard, tempel sendiri)") {
                                    startBroadcastBatch(ids, message, auto = false)
                                },
                                SheetItem("Otomatis (isi & klik kirim, fallback clipboard)") {
                                    startBroadcastBatch(ids, message, auto = true)
                                }
                            )
                        )
                    )
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startBroadcastBatch(ids: List<Int>, message: String, auto: Boolean) {
        broadcastQueue.clear()
        broadcastSentIds.clear()
        broadcastQueue.addAll(ids.distinct())
        broadcastMessage = message
        broadcastTotal = broadcastQueue.size
        broadcastUseAuto = auto
        broadcastNext()
    }

    private fun broadcastNext() {
        while (broadcastQueue.isNotEmpty() && broadcastSentIds.contains(broadcastQueue[0])) {
            broadcastQueue.removeAt(0)
        }
        if (broadcastQueue.isEmpty()) {
            endBroadcast()
            toast("Semua pesan sudah diproses (anti-dobel)")
            return
        }
        val id = broadcastQueue.removeAt(0)
        broadcastSentIds.add(id)
        val slot = store.slots().firstOrNull { it.id == id }
        if (slot == null) {
            broadcastNext()
            return
        }
        val name = agentName(slot)
        val finalMsg = broadcastMessage.replace("{nama}", name)
        copyToClipboard(finalMsg)
        openSlot(id)
        val done = broadcastSentIds.size
        broadcastNextButton.text = if (broadcastQueue.isEmpty()) "Selesai" else "Berikutnya ›"
        broadcastBar.visibility = View.VISIBLE
        if (broadcastUseAuto) {
            broadcastText.text = "📣 $done/$broadcastTotal · Mengirim ke $name…"
            handler.postDelayed({
                val wv = slotViews[id]
                if (wv == null) {
                    broadcastText.text = "📣 $done/$broadcastTotal · Disalin untuk $name (slot belum siap)."
                    return@postDelayed
                }
                wv.evaluateJavascript("window.__museHubSendMessage && window.__museHubSendMessage(" + JSONObject.quote(finalMsg) + ")") { res ->
                    if (res == "\"sent\"") {
                        store.addLog(id, "Broadcast otomatis terkirim")
                        broadcastText.text = "✓ $done/$broadcastTotal · Terkirim ke $name"
                    } else {
                        store.addLog(id, "Broadcast disalin (fallback manual)")
                        broadcastText.text = "📣 $done/$broadcastTotal · Kolom chat tidak ditemukan, pesan disalin untuk $name."
                    }
                }
            }, 850)
        } else {
            store.addLog(id, "Pesan massal disiapkan")
            broadcastText.text = "📣 $done/$broadcastTotal · Pesan untuk $name sudah tersalin. Tempel lalu kirim."
        }
    }

    private fun endBroadcast() {
        broadcastQueue.clear()
        broadcastSentIds.clear()
        broadcastBar.visibility = View.GONE
    }

    // =====================================================================
    // Pengingat
    // =====================================================================

    private fun addReminder() {
        val slots = store.sortedSlots()
        if (slots.isEmpty()) {
            toast("Belum ada akun")
            return
        }
        val items = slots.map { slot ->
            SheetItem(displayName(slot)) {
                pickTime(8 * 60) { minutes ->
                    val r = store.addReminder(slot.id, minutes / 60, minutes % 60)
                    Reminders.schedule(this, r)
                    toast("Pengingat dipasang. Bisa telat beberapa menit saat HP hemat daya.")
                    refreshLists()
                }
            }
        }
        showSheet("Pengingat untuk akun mana?", listOf("Akun" to items))
    }

    private fun confirmRemoveReminder(r: Reminder) {
        AlertDialog.Builder(this)
            .setTitle("Hapus pengingat ${clock(r.hour * 60 + r.minute)}?")
            .setPositiveButton("Hapus") { _, _ ->
                Reminders.cancel(this, r.id)
                store.removeReminder(r.id)
                refreshLists()
                snack("Pengingat dihapus", "URUNGKAN") {
                    store.putReminder(r)
                    Reminders.schedule(this, r)
                    refreshLists()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // =====================================================================
    // Elemen antarmuka bersama: pindah slot, error, progres, badge, snackbar, lembar menu, panduan
    // =====================================================================

    private fun buildSwitcher() = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(Palette.BG)
        visibility = View.GONE
        switcherRow = ui.row().apply { setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8)) }
        addView(switcherRow)
    }

    /** Bilah chip akun di atas slot, untuk pindah akun tanpa kembali ke daftar. */
    private fun renderSwitcher(activeId: Int) {
        switcherRow.removeAllViews()
        var activeChip: View? = null
        switcherRow.addView(
            ui.text("‹ Akun", 12.5f, Palette.BRAND_TEXT, bold = true).apply {
                background = ui.rounded(Palette.BRAND_SOFT, 99)
                setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(9))
                ui.ripple(this, 99)
                setOnClickListener { showHome() }
            }
        )
        for (slot in store.sortedSlots()) {
            val s = states[slot.id]
            val active = slot.id == activeId
            val chip = ui.row().apply {
                background = ui.rounded(
                    if (active) Palette.BRAND_SOFT else Palette.SURFACE, 99,
                    if (active) Color_BRAND_BORDER else Palette.BORDER
                )
                setPadding(ui.dp(5), ui.dp(5), ui.dp(12), ui.dp(5))
                ui.ripple(this, 99)
                setOnClickListener { openSlot(slot.id) }
                addView(ui.avatar(agentName(slot), if (slot.color >= 0) slot.color else slot.id, 26, 11f, pack = store.avatarPack))
                addView(
                    ui.text(
                        agentName(slot), 12.5f, if (active) Palette.BRAND_TEXT else Palette.TEXT_2,
                        bold = active, lines = 1
                    ).apply { setPadding(ui.dp(8), 0, 0, 0) }
                )
                val n = (s?.unread ?: 0) + (s?.approvals ?: 0)
                if (!active && n > 0) {
                    addView(ui.hgap(6))
                    addView(ui.text("$n", 10.5f, Color.WHITE, bold = true).apply {
                        background = ui.rounded(Palette.BADGE, 99)
                        setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(2))
                    })
                }
            }
            switcherRow.addView(ui.hgap(8))
            switcherRow.addView(chip)
            if (active) activeChip = chip
        }
        if (lastSwitcherActive != activeId) {
            lastSwitcherActive = activeId
            activeChip?.let { c ->
                switcherBar.post { switcherBar.smoothScrollTo((c.left - ui.dp(56)).coerceAtLeast(0), 0) }
            }
        }
    }

    private fun buildErrorOverlay(): LinearLayout = ui.column(32, 0).apply {
        setBackgroundColor(Palette.BG)
        gravity = Gravity.CENTER
        isClickable = true
        visibility = View.GONE
        addView(ui.mascot(72))
        addView(ui.headline("Tidak bisa terhubung", 22f, Palette.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(18), 0, ui.dp(8))
        })
        errorMsg = ui.text("", 13.5f, Palette.TEXT_2).apply { gravity = Gravity.CENTER }
        addView(errorMsg)
        addView(ui.primaryButton("Coba lagi") { retryCurrent() }, ui.lp(28))
        addView(
            ui.smallButton("Kembali ke daftar akun") { showHome() },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                topMargin = ui.dp(14)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )
    }

    private fun friendlyError(raw: String): String {
        val text = when {
            raw.contains("INTERNET_DISCONNECTED") || raw.contains("NAME_NOT_RESOLVED") || raw.contains("ADDRESS_UNREACHABLE") ->
                "Tidak ada koneksi internet, atau alamat Muse tidak ditemukan. Periksa sinyal atau VPN, lalu coba lagi."
            raw.contains("TIMED_OUT") -> "Koneksi terlalu lambat sehingga waktu habis. Coba lagi sebentar lagi."
            raw.contains("SSL") || raw.contains("CERT") ->
                "Sambungan aman gagal. Periksa tanggal dan jam HP, lalu coba lagi."
            else -> "Halaman Muse gagal dimuat."
        }
        return "$text\n\n($raw)\nAplikasi juga mencoba lagi otomatis."
    }

    private fun retryCurrent() {
        val id = (current as? WebView)?.let { slotIdOf(it) } ?: return
        states[id]?.apply {
            loadError = null
            errorThisLoad = false
        }
        retries[id] = 0
        slotViews[id]?.reload()
        updateChrome()
    }

    private fun raiseOverlays() {
        errorOverlay.bringToFront()
        progressBar.bringToFront()
    }

    /** Menyegarkan bilah progres, layar error, bilah pindah slot, dan badge sesuai tampilan sekarang. */
    private fun updateChrome() {
        if (!::progressBar.isInitialized || !::errorOverlay.isInitialized) return
        val id = (current as? WebView)?.let { slotIdOf(it) }
        val s = id?.let { states[it] }
        val p = s?.progress ?: 100
        if (id != null && p in 1..99) {
            progressBar.visibility = View.VISIBLE
            progressBar.scaleX = p / 100f
        } else {
            progressBar.visibility = View.GONE
        }
        val err = s?.loadError
        if (id != null && err != null) {
            errorMsg.text = friendlyError(err)
            errorOverlay.visibility = View.VISIBLE
        } else {
            errorOverlay.visibility = View.GONE
        }
        if (id != null) {
            switcherBar.visibility = View.VISIBLE
            renderSwitcher(id)
        } else {
            switcherBar.visibility = View.GONE
        }
        if (::talkModeBar.isInitialized) {
            val inTalk = current === talkView || current === localTalkView
            talkModeBar.visibility = if (inTalk) View.VISIBLE else View.GONE
            if (inTalk) renderTalkModeBar()
        }
        updateBadges()
    }

    private fun needsAttention(id: Int): Boolean {
        val s = states[id] ?: return false
        return slotViews.containsKey(id) && (s.approvals > 0 || s.expired || isIdle(s) || s.unread > 0)
    }

    private fun matchesFilter(id: Int, key: String): Boolean {
        val s = states[id] ?: return false
        if (!slotViews.containsKey(id)) return false
        return when (key) {
            "active" -> true
            "unread" -> s.unread > 0
            "approval" -> s.approvals > 0
            "idle" -> isIdle(s)
            else -> false
        }
    }

    private fun updateBadges() {
        if (!::tabHome.isInitialized) return
        val active = states.filterKeys { slotViews.containsKey(it) }.values
        setBadge(tabHome, active.sumOf { it.unread })
        setBadge(tabMonitor, store.slots().count { needsAttention(it.id) })
        setBadge(tabTalk, talkUnread)
    }

    private fun setBadge(tab: LinearLayout, count: Int) {
        val badge = tab.tag as? TextView ?: return
        badge.text = if (count > 9) "9+" else "$count"
        badge.visibility = if (count > 0) View.VISIBLE else View.GONE
    }

    private fun buildSnackBar() = ui.row().apply {
        background = ui.rounded(Palette.SURFACE_3, 16, Palette.BORDER)
        setPadding(ui.dp(16), ui.dp(6), ui.dp(6), ui.dp(6))
        visibility = View.GONE
        snackText = ui.text("", 13.5f, Palette.TEXT, lines = 3)
        addView(snackText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            topMargin = ui.dp(8)
            bottomMargin = ui.dp(8)
        })
        snackAction = ui.text("URUNGKAN", 12.5f, Palette.BRAND_TEXT, bold = true).apply {
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
            ui.ripple(this, 99)
            visibility = View.GONE
        }
        addView(snackAction)
    }

    /** Pesan singkat di atas navigasi. Dengan [label] dan [action], ada tombol Urungkan. */
    private fun snack(message: String, label: String? = null, action: (() -> Unit)? = null) {
        if (!::snackBar.isInitialized) return
        snackText.text = message
        if (label != null && action != null) {
            snackAction.text = label
            snackAction.visibility = View.VISIBLE
            snackAction.setOnClickListener {
                handler.removeCallbacks(snackHide)
                snackBar.visibility = View.GONE
                action()
            }
        } else {
            snackAction.visibility = View.GONE
            snackAction.setOnClickListener(null)
        }
        snackBar.visibility = View.VISIBLE
        handler.removeCallbacks(snackHide)
        handler.postDelayed(snackHide, if (action != null) 6000L else 2800L)
    }

    /** Lembar menu dari bawah, dikelompokkan per bagian. */
    private fun showSheet(title: String, sections: List<Pair<String, List<SheetItem>>>) {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val body = ui.column(8, 8).apply { background = ui.sheetBackground() }
        body.addView(View(this).apply {
            background = ui.rounded(Color.parseColor("#33FFFFFF"), 99)
            layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ui.dp(6)
                bottomMargin = ui.dp(12)
            }
        })
        body.addView(ui.text(title, 16f, Palette.TEXT, bold = true, lines = 2).apply {
            setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(2))
        })
        val inner = ui.column(0, 0)
        sections.forEach { (heading, items) ->
            inner.addView(ui.section(heading))
            items.forEach { item ->
                inner.addView(
                    ui.text(item.label, 15f, if (item.danger) Palette.DANGER else Palette.TEXT, lines = 2).apply {
                        setPadding(ui.dp(14), ui.dp(15), ui.dp(14), ui.dp(15))
                        ui.ripple(this, 14)
                        setOnClickListener {
                            dialog.dismiss()
                            item.action()
                        }
                    }
                )
            }
        }
        inner.addView(ui.gap(12))
        body.addView(ScrollView(this).apply { addView(inner) })
        dialog.setContentView(body)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH_PARENT, WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        dialog.show()
    }

    private fun checkTalkConnected() {
        if (!::talkView.isInitialized) return
        talkView.evaluateJavascript(
            "(function(){try{return !!localStorage.getItem('musetalk-bridge-config');}catch(e){return false;}})()"
        ) { r ->
            val ok = r == "true"
            if (ok != talkConnected) {
                talkConnected = ok
                if (current === home) renderHome()
            }
        }
    }

    /** Panduan awal 3 langkah. Hilang sendiri setelah semua selesai. */
    private fun addOnboarding() {
        if (store.onboardingDismissed) return
        val slots = store.slots()
        val step1 = slots.isNotEmpty()
        val step2 = slots.any { store.detectedName(it.id).isNotEmpty() }
        val step3 = talkConnected
        if (step1 && step2 && step3) {
            store.onboardingDismissed = true
            return
        }
        val done = listOf(step1, step2, step3).count { it }
        homeList.addView(ui.card().apply {
            addView(ui.text("Mulai dalam 3 langkah", 15.5f, Palette.TEXT, bold = true))
            addView(ui.text("$done dari 3 selesai", 12.5f, Palette.MUTED).apply { setPadding(0, ui.dp(4), 0, ui.dp(6)) })
            addView(ui.stepRow(1, "Tambah akun pertama", "Satu slot untuk satu akun Muse.", step1) { addSlot() })
            addView(
                ui.stepRow(2, "Login ke Muse", "Buka slot lalu masuk. Nama agen terdeteksi otomatis.", step2) {
                    val first = slots.firstOrNull()
                    if (first != null) openSlot(first.id) else toast("Tambah akun dulu")
                }
            )
            addView(ui.stepRow(3, "Hubungkan Convo", "Isi nama lalu sambungkan ke ruang obrolan.", step3) { showView(talkView) })
            addView(ui.text("Sembunyikan panduan", 12.5f, Palette.MUTED).apply {
                setPadding(0, ui.dp(10), 0, ui.dp(4))
                setOnClickListener {
                    store.onboardingDismissed = true
                    renderHome()
                }
            })
        }, ui.lp(16))
    }

    // =====================================================================
    // Pemantauan: diam, hemat RAM, ringkasan widget
    // =====================================================================

    private fun checkIdle() {
        val limit = store.idleMinutes * 60_000L
        val now = System.currentTimeMillis()
        for (slot in store.slots()) {
            val s = states[slot.id] ?: continue
            if (!slotViews.containsKey(slot.id) || s.sleeping) continue
            if (!s.idleNotified && now - s.lastActivity >= limit) {
                s.idleNotified = true
                store.addLog(slot.id, "Diam ${store.idleMinutes} menit")
                Notifier.showSlot(
                    this, slot.id, Notifier.KIND_IDLE,
                    "${displayName(slot)} diam",
                    "Tidak ada aktivitas selama ${store.idleMinutes} menit. Ketuk untuk membuka."
                )
            }
        }
    }

    private fun checkSleep() {
        val limit = store.sleepMinutes * 60_000L
        val now = System.currentTimeMillis()
        val slots = store.slots().associateBy { it.id }
        if (limit > 0) {
            for (id in slotViews.keys.toList()) {
                val slot = slots[id] ?: continue
                val s = states[id] ?: continue
                if (slot.priority || current === slotViews[id]) continue
                if (now - s.lastOpened >= limit) sleepSlot(id)
            }
        }
        val mem = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
        if (mem.lowMemory) sleepOldest()
    }

    private fun sleepOldest() {
        val slots = store.slots().associateBy { it.id }
        slotViews.keys
            .filter { id -> slots[id]?.priority != true && current !== slotViews[id] }
            .minByOrNull { states[it]?.lastOpened ?: 0L }
            ?.let { sleepSlot(it) }
    }

    private fun sleepSlot(id: Int) {
        val wv = slotViews.remove(id) ?: return
        stage.removeView(wv)
        wv.destroy()
        states[id]?.sleeping = true
        store.addLog(id, "Ditidurkan untuk hemat RAM")
        refreshLists()
    }

    private fun updateSummary() {
        if (!::store.isInitialized) return
        val active = states.filterKeys { slotViews.containsKey(it) }.values
        val text = "${slotViews.size}/${store.slots().size}|${active.sumOf { it.unread }}|" +
            "${active.sumOf { it.approvals }}|${active.count { isIdle(it) }}"
        if (text != lastSummary) {
            lastSummary = text
            store.summary = text
            SummaryWidget.update(this)
        }
    }

    // =====================================================================
    // Slot akun
    // =====================================================================

    private fun openSlot(id: Int) {
        val s = states.getOrPut(id) { SlotState() }
        val wv = slotViews[id] ?: createSlotView(id).also {
            slotViews[id] = it
            stage.addView(it, full())
            if (s.sleeping) {
                s.sleeping = false
                s.lastActivity = System.currentTimeMillis()
                s.idleNotified = false
                store.addLog(id, "Dibangunkan dari mode hemat RAM")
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
        applyDark(wv)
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

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                states[id]?.let {
                    it.errorThisLoad = false
                    it.progress = 5
                }
                updateChrome()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!docStart) view.evaluateJavascript(MuseObserver.JS, null)
                states[id]?.let {
                    it.progress = 100
                    if (!it.errorThisLoad) it.loadError = null
                }
                updateChrome()
            }

            // Pulih otomatis bila halaman gagal dimuat (maks. 5 kali, jeda makin panjang).
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                states[id]?.let {
                    it.loadError = error.description.toString()
                    it.errorThisLoad = true
                }
                updateChrome()
                val n = (retries[id] ?: 0) + 1
                retries[id] = n
                if (n <= 5) {
                    store.addLog(id, "Gagal memuat, mencoba lagi ($n/5)")
                    handler.postDelayed({ if (slotViews[id] === view) view.reload() }, 15_000L * n)
                }
            }

            // Pulih otomatis bila halaman crash.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                handler.post { recoverSlot(id, view) }
                return true
            }
        }
        wv.webChromeClient = chromeClient()
        wv.loadUrl(store.museUrl)
        return wv
    }

    private fun recoverSlot(id: Int, dead: WebView) {
        if (slotViews[id] !== dead) return
        val wasCurrent = current === dead
        slotViews.remove(id)
        stage.removeView(dead)
        dead.destroy()
        store.addLog(id, "Halaman crash, dimuat ulang otomatis")
        val fresh = createSlotView(id)
        slotViews[id] = fresh
        stage.addView(fresh, full())
        if (wasCurrent) {
            current = null
            showView(fresh)
        } else {
            current?.bringToFront()
        }
    }

    /** Laporan dari skrip pengamat di halaman Muse. Dipanggil di thread latar. */
    inner class SlotBridge(private val id: Int) {
        @JavascriptInterface
        fun onIdentity(name: String) = runOnUiThread {
            retries[id] = 0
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
            val slot = store.slots().firstOrNull { it.id == id } ?: return@runOnUiThread
            val clean = preview.take(140).ifEmpty { "(tanpa teks)" }
            store.addLog(id, "Pesan baru: " + clean.take(60))
            if (store.talkRelayAuto) {
                store.addLocalTalk(agentName(slot), clean, isUser = false, slotId = id)
                if (current === localTalkView) renderLocalTalk()
            }
            if (chainActive && id == chainWaitingSlotId) {
                chainWaitingSlotId = -1
                chainLastReply = clean
                if (!store.talkRelayAuto) {
                    store.addLocalTalk(agentName(slot), clean, isUser = false, slotId = id)
                    if (current === localTalkView) renderLocalTalk()
                }
                if (chainQueue.isNotEmpty()) {
                    confirmNextChainStep()
                } else {
                    stopChain(completed = true)
                }
            }
            if (!isViewing(id)) {
                s.unread++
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
            if (grew) {
                val slot = store.slots().firstOrNull { it.id == id } ?: return@runOnUiThread
                store.addLog(id, "Approval tertunda: $count")
                if (!isViewing(id)) {
                    Notifier.showSlot(
                        this@MainActivity, id, Notifier.KIND_APPROVAL,
                        "${displayName(slot)} menunggu persetujuan", "$count approval tertunda. Ketuk untuk membuka."
                    )
                }
            }
            refreshLists()
        }

        @JavascriptInterface
        fun onApprovalDetail(count: Int, preview: String) = runOnUiThread {
            states[id]?.let {
                it.approvals = count
                it.approvalPreview = preview.take(120)
            }
            refreshLists()
        }

        @JavascriptInterface
        fun onSession(vmState: String, vmName: String, expired: Boolean) = runOnUiThread {
            val s = states[id] ?: return@runOnUiThread
            if (!expired) retries[id] = 0
            val newlyExpired = expired && !s.expired
            s.expired = expired
            if (vmState.isNotEmpty()) s.vmState = vmState.take(30)
            if (vmName.isNotEmpty()) s.vmName = vmName.take(40)
            if (newlyExpired) {
                val slot = store.slots().firstOrNull { it.id == id } ?: return@runOnUiThread
                store.addLog(id, "Sesi habis")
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
        val s = states[slot.id]
        val alive = slotViews.containsKey(slot.id)
        val actions = mutableListOf(
            SheetItem("Buka slot") { openSlot(slot.id) },
            SheetItem("Bangunkan (salin pesan)") { wakeSlot(slot) },
            SheetItem("Muat ulang") { reloadSlot(slot.id) }
        )
        if (s != null && alive && s.approvals > 0) {
            actions += SheetItem("✓ Setujui izin (${s.approvals})") { respondApproval(slot, true) }
            actions += SheetItem("✕ Tolak izin", danger = true) { respondApproval(slot, false) }
        }
        val settings = listOf(
            SheetItem("Ganti nama") {
                prompt("Nama slot", slot.name) { v ->
                    store.update(slot.id) { it.copy(name = v) }
                    refreshLists()
                }
            },
            SheetItem("Catatan") {
                prompt("Catatan untuk ${slot.name}", slot.note, InputType.TYPE_CLASS_TEXT, false, allowEmpty = true) { v ->
                    store.update(slot.id) { it.copy(note = v) }
                    refreshLists()
                }
            },
            SheetItem(if (slot.pinned) "Lepas sematan" else "Sematkan di atas") {
                store.update(slot.id) { it.copy(pinned = !it.pinned) }
                refreshLists()
            },
            SheetItem(if (slot.priority) "Hapus prioritas" else "Jadikan prioritas (tidak pernah ditidurkan)") {
                store.update(slot.id) { it.copy(priority = !it.priority) }
                refreshLists()
            },
            SheetItem("Grup") {
                prompt("Nama grup (kosongkan untuk tanpa grup)", slot.group, InputType.TYPE_CLASS_TEXT, true, allowEmpty = true) { v ->
                    store.update(slot.id) { it.copy(group = v) }
                    refreshLists()
                }
            },
            SheetItem("Warna avatar") { pickColor(slot) },
            SheetItem("Pindah ke atas") {
                store.move(slot.id, -1)
                refreshLists()
            },
            SheetItem("Pindah ke bawah") {
                store.move(slot.id, 1)
                refreshLists()
            }
        )
        showSheet(
            displayName(slot),
            listOf(
                "Tindakan" to actions,
                "Atur" to settings,
                "Lainnya" to listOf(SheetItem("Hapus slot", danger = true) { confirmDelete(slot) })
            )
        )
    }

    private fun reloadSlot(id: Int) {
        val wv = slotViews[id]
        if (wv == null) toast("Slot ini belum dibuka") else wv.reload()
    }

    private fun pickColor(slot: Slot) {
        val names = listOf("Otomatis", "Sage", "Eucalyptus", "Zaitun", "Lumut", "Terakota", "Pasir")
        showSheet(
            "Warna avatar",
            listOf("Pilih warna" to names.mapIndexed { i, name ->
                SheetItem(name) {
                    store.update(slot.id) { it.copy(color = i - 1) }
                    refreshLists()
                }
            })
        )
    }

    private fun confirmDelete(slot: Slot) {
        AlertDialog.Builder(this)
            .setTitle("Hapus ${slot.name}?")
            .setMessage("Login, catatan, dan pengingat slot ini ikut dihapus.")
            .setPositiveButton("Hapus") { _, _ -> deleteSlot(slot.id) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun deleteSlot(id: Int) {
        val all = store.slots()
        val slot = all.firstOrNull { it.id == id } ?: return
        val index = all.indexOf(slot)
        val detected = store.detectedName(id)
        val reminders = store.reminders().filter { it.slotId == id }

        slotViews.remove(id)?.let {
            stage.removeView(it)
            it.destroy()
        }
        states.remove(id)
        reminders.forEach { Reminders.cancel(this, it.id) }
        store.remove(id)

        // Data login baru benar-benar dihapus setelah masa Urungkan lewat.
        val finalize = Runnable {
            pendingDeletes.remove(id)
            if (multiProfile) {
                try {
                    ProfileStore.getInstance().deleteProfile(profileName(id))
                } catch (_: Exception) {
                }
            }
        }
        pendingDeletes[id] = finalize
        handler.postDelayed(finalize, 7000)
        showHome()
        snack("${slot.name} dihapus", "URUNGKAN") {
            pendingDeletes.remove(id)?.let { handler.removeCallbacks(it) }
            store.insertSlot(index, slot)
            store.setDetectedName(id, detected)
            reminders.forEach {
                store.putReminder(it)
                Reminders.schedule(this, it)
            }
            refreshLists()
        }
    }

    // =====================================================================
    // Muse Talk
    // =====================================================================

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

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                handler.post { recoverTalk(view) }
                return true
            }
        }
        wv.webChromeClient = chromeClient()
        wv.addJavascriptInterface(TalkBridge(), "AndroidTalk")
        wv.loadUrl(TALK_URL)
        return wv
    }

    private fun recoverTalk(dead: WebView) {
        if (talkView !== dead) return
        val wasCurrent = current === dead
        stage.removeView(dead)
        dead.destroy()
        talkView = createTalkView()
        stage.addView(talkView, 0, full())
        if (wasCurrent) {
            current = null
            showView(talkView)
        }
    }

    /** Memasukkan teks yang dibagikan ke kolom pesan Muse Talk (tidak dikirim otomatis). */
    private fun insertIntoTalk(text: String) {
        val js = "(function(t){var m=document.getElementById('message');" +
            "if(!m||m.offsetParent===null)return false;" +
            "m.value=m.value?m.value+' '+t:t;" +
            "m.dispatchEvent(new Event('input',{bubbles:true}));m.focus();return true;})(" +
            JSONObject.quote(text) + ")"
        talkView.evaluateJavascript(js) { r ->
            if (r != "true") toast("Hubungkan Convo dulu, lalu bagikan lagi")
        }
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
            runOnUiThread {
                if (!(resumed && current === talkView)) {
                    talkUnread++
                    updateBadges()
                }
            }
        }

        @JavascriptInterface
        fun onMentionRoute(from: String, text: String) = runOnUiThread {
            maybeStartChainFromMention(text)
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

    // =====================================================================
    // WebView umum dan dialog
    // =====================================================================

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
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            val id = slotIdOf(view) ?: return
            states[id]?.progress = newProgress
            if (view === current) updateChrome()
        }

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

    private fun prompt(
        title: String,
        value: String,
        type: Int = InputType.TYPE_CLASS_TEXT,
        singleLine: Boolean = true,
        allowEmpty: Boolean = false,
        onOk: (String) -> Unit
    ) {
        val input = EditText(this).apply {
            setText(value)
            inputType = if (singleLine) type else type or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            if (singleLine) setSingleLine() else minLines = 3
        }
        val box = FrameLayout(this).apply {
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Simpan") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty() || allowEmpty) onOk(text)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun toast(msg: String) = snack(msg)

    // =====================================================================
    // Tema, Wallpaper, Avatar Pack, Approval, & Relay Lokal Muse Talk
    // =====================================================================

    private fun editTheme() {
        val options = listOf(
            "sage" to "Moss Sage (Stitch Default)",
            "violet" to "Violet Nocturne",
            "crimson" to "Crimson Obsidian",
            "aurora" to "Aurora Slate"
        )
        showSheet("Tema aplikasi", listOf("Pilih palet warna" to options.map { (k, label) ->
            SheetItem((if (store.themePreset == k) "● " else "") + label) {
                store.themePreset = k
                recreate()
            }
        }))
    }

    private fun editWallpaper() {
        val options = listOf(
            "none" to "Polos",
            "mist" to "Kabut Lembut",
            "forest" to "Rimba Gelap",
            "ember" to "Bara Hangat",
            "aurora" to "Aurora Malam"
        )
        val items = options.map { (k, label) ->
            SheetItem((if (store.wallpaperPreset == k) "● " else "") + label) {
                store.wallpaperPreset = k
                recreate()
            }
        } + listOf(
            SheetItem((if (store.wallpaperPreset == "custom") "● " else "") + "🖼 Pilih gambar dari Galeri…") {
                wallpaperLauncher.launch(arrayOf("image/*"))
            },
            SheetItem((if (isAnimatedWallpaper()) "● " else "") + "🎬 Pilih Video / GIF dari Galeri…") {
                mediaWallpaperLauncher.launch(arrayOf("video/*", "image/gif", "image/webp"))
            }
        )
        showSheet("Wallpaper latar", listOf("Pilih latar halaman (video/GIF auto-pause)" to items))
    }

    private fun saveCustomWallpaper(uri: Uri) {
        try {
            val outFile = java.io.File(filesDir, "custom_wallpaper.jpg")
            contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            store.wallpaperPreset = "custom"
            recreate()
        } catch (_: Exception) {
            toast("Gagal memuat gambar wallpaper")
        }
    }

    private fun saveCustomMediaWallpaper(uri: Uri) {
        try {
            val mime = contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
            val isGif = mime.contains("gif") || mime.contains("webp")
            val fileName = if (isGif) "custom_wallpaper.gif" else "custom_wallpaper.mp4"
            val outFile = java.io.File(filesDir, fileName)
            contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            store.wallpaperPreset = if (isGif) "custom_gif" else "custom_video"
            recreate()
        } catch (_: Exception) {
            toast("Gagal memuat video/GIF wallpaper")
        }
    }

    private fun buildAnimatedWallpaper(): FrameLayout? {
        val preset = store.wallpaperPreset
        if (preset != "custom_video" && preset != "custom_gif") return null
        val host = FrameLayout(this)

        if (preset == "custom_gif") {
            val file = java.io.File(filesDir, "custom_wallpaper.gif")
            if (!file.exists()) return null
            val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        val maxSide = maxOf(w, h)
                        if (maxSide > 720) {
                            val ratio = 720f / maxSide.toFloat()
                            decoder.setTargetSize((w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1))
                        }
                    }
                    iv.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        wallpaperGif = drawable
                    }
                } catch (_: Exception) {
                }
            } else {
                try {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath)
                    if (bmp != null) iv.setImageBitmap(bmp)
                } catch (_: Exception) {
                }
            }
            host.addView(iv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        } else {
            val file = java.io.File(filesDir, "custom_wallpaper.mp4")
            if (!file.exists()) return null
            val tv = TextureView(this)
            tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    try {
                        val mp = MediaPlayer().apply {
                            setDataSource(file.absolutePath)
                            setSurface(Surface(surface))
                            isLooping = true
                            setVolume(0f, 0f)
                            setOnPreparedListener { player ->
                                wallpaperVideoReady = true
                                applyVideoCenterCrop(tv, player.videoWidth, player.videoHeight)
                                if (shouldAnimateWallpaper()) player.start()
                            }
                            prepareAsync()
                        }
                        wallpaperPlayer = mp
                    } catch (_: Exception) {
                    }
                }

                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                    wallpaperPlayer?.let { if (wallpaperVideoReady) applyVideoCenterCrop(tv, it.videoWidth, it.videoHeight) }
                }

                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    wallpaperVideoReady = false
                    try {
                        wallpaperPlayer?.release()
                    } catch (_: Exception) {
                    }
                    wallpaperPlayer = null
                    return true
                }

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
            host.addView(tv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }

        // Lapisan gelap agar teks tetap nyaman dibaca.
        host.addView(View(this).apply { setBackgroundColor(Color.parseColor("#B8111510")) }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        return host
    }

    private fun applyVideoCenterCrop(tv: TextureView, videoW: Int, videoH: Int) {
        if (videoW <= 0 || videoH <= 0 || tv.width <= 0 || tv.height <= 0) return
        val vw = tv.width.toFloat()
        val vh = tv.height.toFloat()
        val scale = maxOf(vw / videoW.toFloat(), vh / videoH.toFloat())
        val sx = (videoW * scale) / vw
        val sy = (videoH * scale) / vh
        val matrix = Matrix().apply {
            setScale(sx, sy, vw / 2f, vh / 2f)
        }
        tv.setTransform(matrix)
    }

    private fun shouldAnimateWallpaper(): Boolean {
        val c = current
        return resumed && lockOverlay.visibility != View.VISIBLE && c != null && c !is WebView
    }

    private fun updateWallpaperPlayback() {
        val active = shouldAnimateWallpaper()
        if (Build.VERSION.SDK_INT >= 28) {
            wallpaperGif?.let { gif ->
                if (active && !gif.isRunning) gif.start() else if (!active && gif.isRunning) gif.stop()
            }
        }
        wallpaperPlayer?.let { mp ->
            if (!wallpaperVideoReady) return@let
            try {
                if (active && !mp.isPlaying) mp.start()
                else if (!active && mp.isPlaying) mp.pause()
            } catch (_: Exception) {
            }
        }
    }

    private fun editAvatarPack() {
        val options = listOf(
            "initials" to "Inisial Huruf",
            "bot" to "Ikon Agen (🤖 ⚡ 🛰️)",
            "plush" to "Maskot Alam (🐸 🌿 🦊)",
            "geo" to "Geometris (◆ ▲ ✦)"
        )
        showSheet("Gaya avatar", listOf("Pilih paket avatar" to options.map { (k, label) ->
            SheetItem((if (store.avatarPack == k) "● " else "") + label) {
                store.avatarPack = k
                refreshLists()
            }
        }))
    }

    private fun respondApproval(slot: Slot, approve: Boolean) {
        val wv = slotViews[slot.id]
        if (wv == null) {
            toast("Slot sedang tidur. Membuka slot…")
            openSlot(slot.id)
            return
        }
        val runAction = {
            val decision = if (approve) "approve" else "deny"
            wv.evaluateJavascript("window.__museHubRespondApproval && window.__museHubRespondApproval('$decision')") { res ->
                when (res) {
                    "\"ok\"" -> {
                        states[slot.id]?.let {
                            it.approvals = (it.approvals - 1).coerceAtLeast(0)
                            if (it.approvals == 0) it.approvalPreview = ""
                        }
                        store.addLog(slot.id, if (approve) "Approval disetujui" else "Approval ditolak")
                        refreshLists()
                        snack(if (approve) "Izin disetujui di ${agentName(slot)}" else "Izin ditolak di ${agentName(slot)}")
                    }
                    "\"sensitive\"" -> {
                        openSlot(slot.id)
                        snack("Permintaan sensitif (sandi/pembayaran) harus ditinjau manual.")
                    }
                    else -> {
                        openSlot(slot.id)
                        snack("Tombol approval tidak ditemukan di layar, silakan tinjau di slot.")
                    }
                }
            }
        }
        if (!store.confirmApproval) {
            runAction()
            return
        }
        val preview = states[slot.id]?.approvalPreview?.takeIf { it.isNotEmpty() }
            ?: "Pastikan kamu sudah memeriksa konteks tugas agen di ${displayName(slot)}."
        AlertDialog.Builder(this)
            .setTitle(if (approve) "Setujui izin di ${agentName(slot)}?" else "Tolak izin di ${agentName(slot)}?")
            .setMessage(preview)
            .setPositiveButton(if (approve) "Setuju" else "Tolak") { _, _ -> runAction() }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun buildTalkModeBar(): LinearLayout = ui.row().apply {
        setBackgroundColor(Palette.BG)
        setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(6))
        visibility = View.GONE
    }

    private fun renderTalkModeBar() {
        talkModeBar.removeAllViews()
        val isLocal = store.talkMode == "local"
        fun tabPill(label: String, active: Boolean, onClick: () -> Unit) =
            ui.text(label, 12.5f, if (active) Palette.ON_BRAND_CONTAINER else Palette.TEXT_2, bold = true).apply {
                gravity = Gravity.CENTER
                background = ui.rounded(if (active) Palette.BRAND_CONTAINER else Palette.SURFACE, 99, if (active) Palette.BRAND_BORDER else Palette.BORDER)
                setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
                ui.ripple(this, 99)
                setOnClickListener { onClick() }
            }
        talkModeBar.addView(tabPill("Supabase", !isLocal) {
            store.talkMode = "supabase"
            showTalk()
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        talkModeBar.addView(ui.hgap(8))
        talkModeBar.addView(tabPill("Relay Lokal (Offline)", isLocal) {
            store.talkMode = "local"
            showTalk()
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }

    private fun buildLocalTalkView(): LinearLayout {
        val root = ui.column(0, 0).apply {
            if (isAnimatedWallpaper()) setBackgroundColor(Color.TRANSPARENT)
            else background = ui.wallpaperBackground(store.wallpaperPreset)
        }
        localTalkList = ui.column(16, 14)
        localTalkScroll = ScrollView(this).apply { addView(localTalkList) }
        root.addView(localTalkScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val input = EditText(this).apply {
            hint = "Ketik pesan atau @Agen1 -> @Agen2: tugas…"
            setHintTextColor(Palette.MUTED)
            setTextColor(Palette.TEXT)
            textSize = 14f
            background = null
            setPadding(ui.dp(14), ui.dp(10), ui.dp(10), ui.dp(10))
            maxLines = 3
        }
        val composer = ui.row().apply {
            background = ui.rounded(Palette.SURFACE_2, 99, Palette.BORDER)
            setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4))
            addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(ui.pillButton("Kirim", Palette.ON_BRAND_CONTAINER, Palette.BRAND_CONTAINER) {
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    store.addLocalTalk("Kamu", txt, isUser = true)
                    input.setText("")
                    renderLocalTalk()
                    maybeStartChainFromMention(txt)
                }
            })
        }
        val dock = ui.column(16, 10).apply {
            addView(composer)
        }
        root.addView(dock, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return root
    }

    private fun renderLocalTalk() {
        localTalkList.removeAllViews()
        localTalkList.addView(header("Relay Lokal", "Ruang tim offline antar akun di perangkat ini"))
        val controls = ui.row().apply { setPadding(0, ui.dp(10), 0, ui.dp(12)) }
        controls.addView(
            ui.smallButton(if (store.talkRelayAuto) "✓ Auto-teruskan agen: ON" else "Auto-teruskan agen: OFF") {
                store.talkRelayAuto = !store.talkRelayAuto
                renderLocalTalk()
            }
        )
        controls.addView(ui.hgap(8))
        controls.addView(ui.smallButton("Salin ke Broadcast") {
            val last = store.localTalkMessages().lastOrNull()?.text ?: ""
            if (last.isEmpty()) toast("Belum ada pesan") else chooseTargets(last)
        })
        controls.addView(ui.hgap(8))
        controls.addView(ui.pillButton("Bersihkan", Palette.ERROR_TEXT, Palette.SURFACE, Palette.ERROR_BORDER) {
            store.clearLocalTalk()
            renderLocalTalk()
        })
        localTalkList.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(controls)
        })

        val msgs = store.localTalkMessages()
        if (msgs.isEmpty()) {
            localTalkList.addView(ui.card().apply {
                addView(ui.text("Ruang relay lokal masih kosong", 15f, Palette.TEXT, bold = true))
                addView(
                    ui.text(
                        "Tulis @NamaAgen untuk mengirim tugas ke slot, atau @Agen1 -> @Agen2: tugas untuk Chain Workflow dengan konfirmasi.",
                        12.5f, Palette.TEXT_2
                    ).apply { setPadding(0, ui.dp(6), 0, 0) }
                )
            }, ui.lp(8))
        } else {
            msgs.forEachIndexed { i, m ->
                val bubble = ui.column(14, 10).apply {
                    background = ui.rounded(
                        if (m.isUser) Palette.BRAND_CONTAINER else Palette.SURFACE,
                        18,
                        if (m.isUser) Palette.BRAND_BORDER else Palette.BORDER
                    )
                    addView(ui.text("${m.sender} · ${stamp(m.time)}", 11f, if (m.isUser) Palette.ON_BRAND_CONTAINER else Palette.BRAND_TEXT, bold = true))
                    addView(ui.text(m.text, 13.5f, if (m.isUser) Palette.ON_BRAND_CONTAINER else Palette.TEXT).apply {
                        setPadding(0, ui.dp(4), 0, 0)
                    })
                }
                val wrap = ui.row().apply {
                    gravity = if (m.isUser) Gravity.END else Gravity.START
                    addView(bubble, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                }
                localTalkList.addView(wrap, ui.lp(if (i == 0) 4 else 10))
            }
            localTalkScroll.post { localTalkScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun maybeStartChainFromMention(rawText: String) {
        val slots = store.sortedSlots()
        if (slots.isEmpty()) return
        val mentionRegex = Regex("@([\\p{L}0-9_.-]+)")
        val matches = mentionRegex.findAll(rawText).toList()
        if (matches.isEmpty()) return

        val targets = mutableListOf<Slot>()
        for (m in matches) {
            val token = m.groupValues[1].trim().lowercase(Locale.getDefault())
            val found = slots.firstOrNull { slot ->
                val a = agentName(slot).lowercase(Locale.getDefault())
                val n = slot.name.lowercase(Locale.getDefault())
                a == token || n == token || a.startsWith(token) || n.replace(" ", "") == token
            }
            if (found != null && targets.none { it.id == found.id }) {
                targets += found
            }
        }
        if (targets.isEmpty()) return

        val cleanedTask = rawText
            .replace(Regex("@[\\p{L}0-9_.-]+(\\s*(->|→|>)\\s*@[\\p{L}0-9_.-]+)*\\s*:?\\s*"), "")
            .trim()
            .ifEmpty { rawText }

        val title = if (targets.size == 1) {
            "Kirim tugas ke ${agentName(targets[0])}?"
        } else {
            "Mulai Chain Workflow (${targets.size} langkah)?"
        }
        val stepsPreview = targets.mapIndexed { i, s -> "${i + 1}. ${displayName(s)}" }.joinToString("\n")
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage("Urutan:\n$stepsPreview\n\nTugas:\n$cleanedTask")
            .setPositiveButton(if (targets.size == 1) "Kirim" else "Mulai Langkah 1") { _, _ ->
                chainQueue.clear()
                chainQueue.addAll(targets.map { it.id })
                chainTask = cleanedTask
                chainLastReply = ""
                chainWaitingSlotId = -1
                chainTotal = targets.size
                chainActive = true
                runNextChainStep()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun confirmNextChainStep() {
        if (!chainActive || chainQueue.isEmpty()) {
            stopChain(completed = true)
            return
        }
        val nextId = chainQueue.first()
        val nextSlot = store.slots().firstOrNull { it.id == nextId }
        if (nextSlot == null) {
            chainQueue.removeAt(0)
            confirmNextChainStep()
            return
        }
        val stepNum = chainTotal - chainQueue.size + 1
        val replyBox = if (chainLastReply.isNotEmpty()) "Balasan agen sebelumnya:\n\"$chainLastReply\"\n\n" else ""
        AlertDialog.Builder(this)
            .setTitle("Langkah $stepNum/$chainTotal · Lanjut ke ${agentName(nextSlot)}?")
            .setMessage("${replyBox}Kirim tugas lanjutan ke ${displayName(nextSlot)}?")
            .setPositiveButton("Kirim ke ${agentName(nextSlot)}") { _, _ -> runNextChainStep() }
            .setNegativeButton("Hentikan") { _, _ -> stopChain(completed = false) }
            .show()
    }

    private fun runNextChainStep() {
        if (!chainActive || chainQueue.isEmpty()) {
            stopChain(completed = true)
            return
        }
        val id = chainQueue.removeAt(0)
        val slot = store.slots().firstOrNull { it.id == id }
        if (slot == null) {
            runNextChainStep()
            return
        }
        val name = agentName(slot)
        val stepNum = chainTotal - chainQueue.size
        val payload = if (chainLastReply.isEmpty()) {
            chainTask
        } else {
            "$chainTask\n\n[Hasil langkah sebelumnya]: $chainLastReply"
        }
        chainWaitingSlotId = id
        copyToClipboard(payload)
        openSlot(id)
        broadcastNextButton.text = if (chainQueue.isEmpty()) "Selesai" else "Lanjut ›"
        broadcastBar.visibility = View.VISIBLE
        broadcastText.text = "⛓ $stepNum/$chainTotal · Mengirim ke $name…"
        store.addLocalTalk("Sistem", "▶ Langkah $stepNum/$chainTotal dikirim ke $name", isUser = false, slotId = id)
        handler.postDelayed({
            val wv = slotViews[id]
            if (wv == null) {
                broadcastText.text = "⛓ $stepNum/$chainTotal · Disalin untuk $name (tempel manual)."
                return@postDelayed
            }
            wv.evaluateJavascript("window.__museHubSendMessage && window.__museHubSendMessage(" + JSONObject.quote(payload) + ")") { res ->
                if (res == "\"sent\"") {
                    store.addLog(id, "Chain langkah $stepNum/$chainTotal dikirim")
                    broadcastText.text = "⛓ $stepNum/$chainTotal · Menunggu balasan $name…"
                } else {
                    store.addLog(id, "Chain langkah $stepNum/$chainTotal disalin")
                    broadcastText.text = "⛓ $stepNum/$chainTotal · Pesan disalin, tempel & kirim ke $name."
                }
            }
        }, 850)
    }

    private fun stopChain(completed: Boolean = false) {
        chainActive = false
        chainQueue.clear()
        chainWaitingSlotId = -1
        broadcastBar.visibility = View.GONE
        if (completed) {
            store.addLocalTalk("Sistem", "✓ Chain workflow selesai", isUser = false)
            if (current === localTalkView) renderLocalTalk()
            snack("✓ Chain workflow selesai")
        } else {
            snack("Chain workflow dihentikan")
        }
    }

    companion object {
        const val ASSET_HOST = "appassets.androidplatform.net"
        const val TALK_URL = "https://$ASSET_HOST/assets/musetalk/index.html"
        val Color_BRAND_BORDER = Palette.BRAND_BORDER
        fun profileName(id: Int) = "slot_$id"
    }
}

/** Satu baris di lembar menu. */
private class SheetItem(val label: String, val danger: Boolean = false, val action: () -> Unit)
