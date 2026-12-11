package id.nanda.musehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
 * Satu Activity berisi:
 *  - Beranda: daftar slot akun Muse (maks. 10), tiap slot WebView dengan profil
 *    terpisah (cookie & storage sendiri). Murni WebView, tanpa API wrapping.
 *  - Muse Talk: web musetalk-bridge (MIT) dari assets, terhubung ke Supabase milikmu.
 * Semua WebView ditumpuk di satu FrameLayout dan tetap hidup saat berpindah.
 */
class MainActivity : ComponentActivity() {

    private lateinit var store: SlotStore
    private lateinit var stage: FrameLayout
    private lateinit var home: ScrollView
    private lateinit var homeList: LinearLayout
    private lateinit var talkView: WebView
    private lateinit var tabHome: Button
    private lateinit var tabTalk: Button

    private val slotViews = mutableMapOf<Int, WebView>()
    private var current: View? = null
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
        tabTalk = tabButton("Muse Talk") { showView(talkView) }
        bar.addView(tabHome, LinearLayout.LayoutParams(0, dp(52), 1f))
        bar.addView(tabTalk, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(root)

        talkView = createTalkView()
        stage.addView(talkView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        homeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(20))
        }
        home = ScrollView(this).apply {
            setBackgroundColor(BG)
            addView(homeList)
        }
        stage.addView(home, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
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
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getStringExtra(Notifier.EXTRA_OPEN) == "talk") showView(talkView)
    }

    override fun onPause() {
        super.onPause()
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
        if (v is WebView) v.requestFocus()
        tabHome.alpha = if (v === talkView) 0.55f else 1f
        tabTalk.alpha = if (v === talkView) 1f else 0.55f
    }

    private fun showHome() {
        renderHome()
        showView(home)
    }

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
        spacer(12)
        val slots = store.slots()
        for (slot in slots) {
            val running = slotViews.containsKey(slot.id)
            val b = card(slot.name + if (running) "   •  aktif" else "") { openSlot(slot.id) }
            b.setOnLongClickListener { slotMenu(slot); true }
            homeList.addView(b, rowParams())
        }
        if (slots.size < SlotStore.MAX) {
            homeList.addView(card("+ Tambah slot") { addSlot() }, rowParams())
        }
        spacer(16)
        homeList.addView(card("Alamat Muse: ${store.museUrl}") { editMuseUrl() }, rowParams())
        homeList.addView(label("Tekan lama slot untuk ganti nama, muat ulang, atau hapus.", 12f, false, MUTED))
    }

    // ---------- Slot akun ----------

    private fun openSlot(id: Int) {
        val wv = slotViews.getOrPut(id) {
            createSlotView(id).also {
                stage.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
        }
        showView(wv)
    }

    @SuppressLint("SetJavaScriptEnabled")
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
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme ?: return false
                if (scheme == "http" || scheme == "https") return false
                openExternal(request.url)
                return true
            }
        }
        wv.webChromeClient = chromeClient()
        wv.loadUrl(store.museUrl)
        return wv
    }

    private fun addSlot() {
        val slot = store.add()
        openSlot(slot.id)
    }

    private fun slotMenu(slot: Slot) {
        AlertDialog.Builder(this)
            .setTitle(slot.name)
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
        onOk: (String) -> Unit
    ) {
        val input = EditText(this).apply {
            setText(value)
            setSingleLine()
            inputType = type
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

    private fun label(s: String, size: Float, bold: Boolean, color: Int = FG) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun card(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 16f
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setTextColor(FG)
        setBackgroundColor(CARD)
        setPadding(dp(16), 0, dp(16), 0)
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

    private fun rowParams() = LinearLayout.LayoutParams(MATCH_PARENT, dp(56)).apply { topMargin = dp(8) }

    private fun spacer(h: Int) = homeList.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(h)))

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
