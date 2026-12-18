package id.nanda.musehub

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import java.io.File
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/** Palet dinamis: default Moss-Charcoal & Soft Sage dari Stitch, dengan preset tambahan. */
object Palette {
    var BG = Color.parseColor("#111510")
    var SURFACE_DIM = Color.parseColor("#0C0F0B")
    var SURFACE_LOW = Color.parseColor("#141913")
    var SURFACE = Color.parseColor("#181D17")
    var SURFACE_2 = Color.parseColor("#20271F")
    var SURFACE_3 = Color.parseColor("#283027")
    var BORDER = Color.parseColor("#663B433A")
    var TEXT = Color.parseColor("#E0E8DB")
    var TEXT_2 = Color.parseColor("#B4BCB0")
    var MUTED = Color.parseColor("#8B9388")
    var BRAND = Color.parseColor("#ACD0A9")
    var ON_BRAND = Color.parseColor("#1C351E")
    var BRAND_2 = Color.parseColor("#466747")
    var BRAND_CONTAINER = Color.parseColor("#3A5A3B")
    var ON_BRAND_CONTAINER = Color.parseColor("#E2F6DE")
    var BRAND_TEXT = Color.parseColor("#ACD0A9")
    var BRAND_SOFT = Color.parseColor("#33ACD0A9")
    var BRAND_BORDER = Color.parseColor("#66ACD0A9")
    var OK = Color.parseColor("#BFEFBD")
    var OK_ACCENT = Color.parseColor("#89B789")
    var OK_SOFT = Color.parseColor("#1B331E")
    var WARN = Color.parseColor("#E8D5A7")
    var WARN_ACCENT = Color.parseColor("#DCE2A2")
    var WARN_SOFT = Color.parseColor("#302B19")
    var DANGER = Color.parseColor("#FFDAD2")
    var ERROR_TEXT = Color.parseColor("#FFB4A3")
    var DANGER_SOFT = Color.parseColor("#7A2310")
    var ERROR_BORDER = Color.parseColor("#59FFB4A3")
    var NEUTRAL_SOFT = Color.parseColor("#283027")
    var BADGE = Color.parseColor("#C75236")
    var ON_BADGE = Color.parseColor("#060606")

    val AVATARS = listOf(
        intArrayOf(Color.parseColor("#3A5A3B"), Color.parseColor("#466747")),
        intArrayOf(Color.parseColor("#2F3F2F"), Color.parseColor("#3A5A3B")),
        intArrayOf(Color.parseColor("#5C622E"), Color.parseColor("#283027")),
        intArrayOf(Color.parseColor("#466747"), Color.parseColor("#1B331E")),
        intArrayOf(Color.parseColor("#7A2310"), Color.parseColor("#283027")),
        intArrayOf(Color.parseColor("#302B19"), Color.parseColor("#5C622E"))
    )

    fun applyTheme(preset: String) {
        when (preset) {
            "violet" -> {
                BG = Color.parseColor("#100E18")
                SURFACE_DIM = Color.parseColor("#0A0910")
                SURFACE_LOW = Color.parseColor("#151221")
                SURFACE = Color.parseColor("#1A1728")
                SURFACE_2 = Color.parseColor("#231F35")
                SURFACE_3 = Color.parseColor("#2D2842")
                BORDER = Color.parseColor("#66494464")
                TEXT = Color.parseColor("#F2EFFA")
                TEXT_2 = Color.parseColor("#C4BED8")
                MUTED = Color.parseColor("#8E88A6")
                BRAND = Color.parseColor("#C4B5FD")
                ON_BRAND = Color.parseColor("#25164D")
                BRAND_2 = Color.parseColor("#6D28D9")
                BRAND_CONTAINER = Color.parseColor("#4C1D95")
                ON_BRAND_CONTAINER = Color.parseColor("#EDE9FE")
                BRAND_TEXT = Color.parseColor("#C4B5FD")
                BRAND_SOFT = Color.parseColor("#338B5CF6")
                BRAND_BORDER = Color.parseColor("#66A78BFA")
                NEUTRAL_SOFT = Color.parseColor("#2D2842")
            }
            "crimson" -> {
                BG = Color.parseColor("#140D0F")
                SURFACE_DIM = Color.parseColor("#0D080A")
                SURFACE_LOW = Color.parseColor("#1A1114")
                SURFACE = Color.parseColor("#211619")
                SURFACE_2 = Color.parseColor("#2B1D21")
                SURFACE_3 = Color.parseColor("#36252A")
                BORDER = Color.parseColor("#665A3B42")
                TEXT = Color.parseColor("#FAEEF0")
                TEXT_2 = Color.parseColor("#D6BEC3")
                MUTED = Color.parseColor("#9C8288")
                BRAND = Color.parseColor("#FDA4AF")
                ON_BRAND = Color.parseColor("#4C0519")
                BRAND_2 = Color.parseColor("#BE123C")
                BRAND_CONTAINER = Color.parseColor("#881337")
                ON_BRAND_CONTAINER = Color.parseColor("#FFE4E6")
                BRAND_TEXT = Color.parseColor("#FDA4AF")
                BRAND_SOFT = Color.parseColor("#33FB7185")
                BRAND_BORDER = Color.parseColor("#66FDA4AF")
                NEUTRAL_SOFT = Color.parseColor("#36252A")
            }
            "aurora" -> {
                BG = Color.parseColor("#0B1317")
                SURFACE_DIM = Color.parseColor("#070D10")
                SURFACE_LOW = Color.parseColor("#101A20")
                SURFACE = Color.parseColor("#152229")
                SURFACE_2 = Color.parseColor("#1C2C35")
                SURFACE_3 = Color.parseColor("#243742")
                BORDER = Color.parseColor("#663A5260")
                TEXT = Color.parseColor("#E6F4F8")
                TEXT_2 = Color.parseColor("#B0C8D2")
                MUTED = Color.parseColor("#7D97A3")
                BRAND = Color.parseColor("#7DD3FC")
                ON_BRAND = Color.parseColor("#082F49")
                BRAND_2 = Color.parseColor("#0284C7")
                BRAND_CONTAINER = Color.parseColor("#075985")
                ON_BRAND_CONTAINER = Color.parseColor("#E0F2FE")
                BRAND_TEXT = Color.parseColor("#7DD3FC")
                BRAND_SOFT = Color.parseColor("#3338BDF8")
                BRAND_BORDER = Color.parseColor("#667DD3FC")
                NEUTRAL_SOFT = Color.parseColor("#243742")
            }
            else -> {
                BG = Color.parseColor("#111510")
                SURFACE_DIM = Color.parseColor("#0C0F0B")
                SURFACE_LOW = Color.parseColor("#141913")
                SURFACE = Color.parseColor("#181D17")
                SURFACE_2 = Color.parseColor("#20271F")
                SURFACE_3 = Color.parseColor("#283027")
                BORDER = Color.parseColor("#663B433A")
                TEXT = Color.parseColor("#E0E8DB")
                TEXT_2 = Color.parseColor("#B4BCB0")
                MUTED = Color.parseColor("#8B9388")
                BRAND = Color.parseColor("#ACD0A9")
                ON_BRAND = Color.parseColor("#1C351E")
                BRAND_2 = Color.parseColor("#466747")
                BRAND_CONTAINER = Color.parseColor("#3A5A3B")
                ON_BRAND_CONTAINER = Color.parseColor("#E2F6DE")
                BRAND_TEXT = Color.parseColor("#ACD0A9")
                BRAND_SOFT = Color.parseColor("#33ACD0A9")
                BRAND_BORDER = Color.parseColor("#66ACD0A9")
                NEUTRAL_SOFT = Color.parseColor("#283027")
            }
        }
    }
}

/** Pembuat komponen tampilan kecil tanpa XML. */
class Ui(private val ctx: Context) {

    private val fontDisplay: Typeface? by lazy { ResourcesCompat.getFont(ctx, R.font.alatsi_400) }
    private val fontBody: Typeface? by lazy { ResourcesCompat.getFont(ctx, R.font.instrument_sans_400) }
    private val fontTitle: Typeface? by lazy { ResourcesCompat.getFont(ctx, R.font.instrument_sans_600) }
    private val fontMono: Typeface? by lazy { ResourcesCompat.getFont(ctx, R.font.source_code_pro_500) }

    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, stroke: Int? = null, strokeWidthDp: Int = 1) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(strokeWidthDp), stroke)
    }

    fun gradient(colors: IntArray, radiusDp: Int, oval: Boolean = false) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            if (oval) shape = GradientDrawable.OVAL else cornerRadius = dp(radiusDp).toFloat()
        }

    fun ripple(view: View, radiusDp: Int) {
        view.foreground = RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#22ACD0A9")), null, rounded(Color.WHITE, radiusDp)
        )
        view.isClickable = true
    }

    fun text(s: String, sizeSp: Float, color: Int = Palette.TEXT, bold: Boolean = false, lines: Int = 0) =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            typeface = if (bold) (fontTitle ?: Typeface.create("sans-serif-medium", Typeface.BOLD))
            else (fontBody ?: Typeface.DEFAULT)
            if (lines > 0) {
                maxLines = lines
                ellipsize = TextUtils.TruncateAt.END
            }
            includeFontPadding = false
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    fun headline(s: String, sizeSp: Float = 26f, color: Int = Palette.TEXT, lines: Int = 0) =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            typeface = fontDisplay ?: Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (lines > 0) {
                maxLines = lines
                ellipsize = TextUtils.TruncateAt.END
            }
            includeFontPadding = false
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    fun mono(s: String, sizeSp: Float = 11.5f, color: Int = Palette.TEXT_2, lines: Int = 1) =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            typeface = fontMono ?: Typeface.MONOSPACE
            if (lines > 0) {
                maxLines = lines
                ellipsize = TextUtils.TruncateAt.END
            }
            includeFontPadding = false
        }

    fun mascot(sizeDp: Int = 44) = ImageView(ctx).apply {
        setImageResource(R.mipmap.ic_launcher_foreground)
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = rounded(Color.parseColor("#12301C"), 14, Palette.BORDER)
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun column(padH: Int = 0, padV: Int = 0) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
    }

    fun row() = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun card(borderColor: Int = Palette.BORDER, onClick: (() -> Unit)? = null) = column(16, 16).apply {
        background = rounded(Palette.SURFACE, 20, borderColor)
        if (onClick != null) {
            ripple(this, 20)
            setOnClickListener { onClick() }
        }
    }

    fun chip(s: String, fg: Int, bg: Int, stroke: Int? = null) = text(s, 11.5f, fg, bold = true).apply {
        background = rounded(bg, 99, stroke)
        setPadding(dp(11), dp(4), dp(11), dp(4))
    }

    fun avatar(label: String, seed: Int, sizeDp: Int = 44, textSp: Float = 15f, pack: String = "initials"): TextView {
        val glyph = when (pack) {
            "bot" -> listOf("🤖", "⚡", "🛰️", "🧠", "🔮", "⚙️")[Math.floorMod(seed, 6)]
            "plush" -> listOf("🐸", "🌿", "🐢", "🦊", "🦉", "🐼")[Math.floorMod(seed, 6)]
            "geo" -> listOf("◆", "▲", "●", "✦", "⬡", "◈")[Math.floorMod(seed, 6)]
            else -> initials(label)
        }
        return text(glyph, if (pack == "initials") textSp else textSp + 2f, Palette.ON_BRAND_CONTAINER, bold = true).apply {
            gravity = Gravity.CENTER
            background = gradient(Palette.AVATARS[Math.floorMod(seed, Palette.AVATARS.size)], 0, oval = true)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    fun wallpaperBackground(preset: String): Drawable {
        if (preset == "custom") {
            val file = File(ctx.filesDir, "custom_wallpaper.jpg")
            if (file.exists()) {
                try {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    var sample = 1
                    while (opts.outWidth / sample > 1080 || opts.outHeight / sample > 1920) sample *= 2
                    val bmpOpts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val bmp = BitmapFactory.decodeFile(file.absolutePath, bmpOpts)
                    if (bmp != null) {
                        return CenterCropBitmapDrawable(bmp, Color.parseColor("#B8111510"))
                    }
                } catch (_: Exception) {
                }
            }
        }
        return when (preset) {
            "mist" -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Palette.SURFACE_2, Palette.BG, Palette.SURFACE_DIM))
            "forest" -> GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#162819"), Palette.BG, Color.parseColor("#0D1510")))
            "ember" -> GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#261513"), Palette.BG, Color.parseColor("#120D0C")))
            "aurora" -> GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#102530"), Palette.BG, Color.parseColor("#141926")))
            else -> GradientDrawable().apply { setColor(Palette.BG) }
        }
    }

    fun slotUsageCard(items: List<Pair<String, Int>>): LinearLayout {
        val maxVal = (items.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        val card = column(16, 14).apply {
            background = rounded(Palette.SURFACE, 20, Palette.BORDER)
        }
        items.forEachIndexed { idx, (name, count) ->
            val top = row().apply {
                if (idx > 0) setPadding(0, dp(10), 0, 0)
            }
            top.addView(text(name, 12.5f, Palette.TEXT, bold = true, lines = 1), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            top.addView(mono("$count", 11.5f, Palette.BRAND_TEXT))
            card.addView(top)

            val track = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                background = rounded(Palette.SURFACE_3, 99)
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(4) }
            }
            val pct = (count.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
            track.addView(View(ctx).apply {
                background = rounded(if (idx == 0) Palette.BRAND else Palette.BRAND_CONTAINER, 99)
                layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, pct)
            })
            if (pct < 1f) {
                track.addView(View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f - pct)
                })
            }
            card.addView(track)
        }
        return card
    }

    fun pillButton(s: String, fg: Int, bg: Int, stroke: Int? = null, onClick: () -> Unit) =
        text(s, 12.5f, fg, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(bg, 99, stroke)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            ripple(this, 99)
            setOnClickListener { onClick() }
        }

    fun activityChart(days: List<Pair<String, Int>>): LinearLayout {
        val maxVal = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        val container = column(16, 14).apply {
            background = rounded(Palette.SURFACE, 20, Palette.BORDER)
        }
        val barsRow = row().apply { gravity = Gravity.BOTTOM }
        days.forEachIndexed { idx, (label, count) ->
            val col = column(2, 0).apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.addView(mono(if (count > 0) "$count" else "·", 10.5f, if (idx == days.lastIndex) Palette.BRAND_TEXT else Palette.MUTED).apply {
                gravity = Gravity.CENTER
            })
            val barH = if (count == 0) dp(6) else dp(12 + (count * 64 / maxVal).coerceAtMost(64))
            col.addView(View(ctx).apply {
                background = rounded(
                    when {
                        count == 0 -> Palette.SURFACE_3
                        idx == days.lastIndex -> Palette.BRAND
                        else -> Palette.BRAND_CONTAINER
                    }, 99
                )
                layoutParams = LinearLayout.LayoutParams(dp(18), barH).apply {
                    topMargin = dp(6)
                    bottomMargin = dp(6)
                }
            })
            col.addView(text(label, 10.5f, if (idx == days.lastIndex) Palette.TEXT else Palette.MUTED, bold = idx == days.lastIndex).apply {
                gravity = Gravity.CENTER
            })
            barsRow.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        container.addView(barsRow)
        return container
    }

    fun primaryButton(s: String, onClick: () -> Unit) =
        text(s, 14f, Palette.ON_BRAND_CONTAINER, bold = true).apply {
            gravity = Gravity.CENTER
            background = gradient(intArrayOf(Palette.BRAND_CONTAINER, Palette.BRAND_2), 99)
            setPadding(dp(18), dp(14), dp(18), dp(14))
            ripple(this, 99)
            setOnClickListener { onClick() }
        }

    fun smallButton(s: String, onClick: () -> Unit) =
        text(s, 12.5f, Palette.BRAND_TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(Palette.SURFACE, 99, Palette.BRAND_BORDER)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            ripple(this, 99)
            setOnClickListener { onClick() }
        }

    fun banner(s: String, fg: Int, bg: Int) = text(s, 12.5f, fg).apply {
        background = rounded(bg, 16)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    fun section(s: String) = text(s.uppercase(), 11f, Palette.MUTED, bold = true).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), dp(22), 0, dp(8))
    }

    /** Baris pengaturan: judul, nilai, dan panah. */
    fun settingRow(title: String, value: String, onClick: () -> Unit) = row().apply {
        background = rounded(Palette.SURFACE, 20, Palette.BORDER)
        setPadding(dp(16), dp(14), dp(14), dp(14))
        ripple(this, 20)
        setOnClickListener { onClick() }
        val col = column()
        col.addView(text(title, 14f, Palette.TEXT, bold = true))
        col.addView(text(value, 12f, Palette.TEXT_2, lines = 2).apply { setPadding(0, dp(4), 0, 0) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(text("›", 22f, Palette.MUTED))
    }

    /** Baris pengaturan dengan sakelar. */
    fun toggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) = row().apply {
        background = rounded(Palette.SURFACE, 20, Palette.BORDER)
        setPadding(dp(16), dp(14), dp(12), dp(14))
        val col = column()
        col.addView(text(title, 14f, Palette.TEXT, bold = true))
        col.addView(text(desc, 12f, Palette.TEXT_2).apply { setPadding(0, dp(4), dp(8), 0) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val sw = Switch(ctx).apply {
            isChecked = checked
            thumbTintList = ColorStateList(states, intArrayOf(Palette.ON_BRAND_CONTAINER, Palette.MUTED))
            trackTintList = ColorStateList(states, intArrayOf(Palette.BRAND_CONTAINER, Palette.SURFACE_3))
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        addView(sw)
        ripple(this, 20)
        setOnClickListener { sw.toggle() }
    }

    fun statTile(
        value: String,
        caption: String,
        accent: Int,
        selected: Boolean = false,
        onClick: (() -> Unit)? = null
    ) = column(16, 14).apply {
        background = rounded(
            if (selected) Palette.SURFACE_2 else Palette.SURFACE, 20,
            if (selected) Palette.BRAND else Palette.BORDER,
            strokeWidthDp = if (selected) 2 else 1
        )
        addView(headline(value, 28f, accent))
        addView(text(caption, 12f, Palette.TEXT_2).apply { setPadding(0, dp(4), 0, 0) })
        if (onClick != null) {
            ripple(this, 20)
            setOnClickListener { onClick() }
        }
    }

    /** Tombol titik tiga di kartu. */
    fun moreButton(onClick: () -> Unit) = text("⋮", 20f, Palette.TEXT_2, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(Palette.SURFACE_2, 99)
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        ripple(this, 99)
        setOnClickListener { onClick() }
    }

    /** Satu langkah di panduan awal. */
    fun stepRow(number: Int, title: String, desc: String, done: Boolean, onClick: () -> Unit) = row().apply {
        setPadding(0, dp(10), 0, dp(10))
        addView(
            text(if (done) "✓" else "$number", 13f, if (done) Palette.ON_BRAND else Palette.BRAND_TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(if (done) Palette.OK_ACCENT else Palette.BRAND_SOFT, 99)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
        )
        val col = column(12, 0)
        col.addView(text(title, 14f, if (done) Palette.MUTED else Palette.TEXT, bold = true))
        col.addView(text(desc, 12f, Palette.TEXT_2).apply { setPadding(0, dp(3), 0, 0) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (!done) {
            addView(text("›", 22f, Palette.MUTED))
            ripple(this, 12)
            setOnClickListener { onClick() }
        }
    }

    /** Latar lembar menu dari bawah: sudut atas membulat. */
    fun sheetBackground() = GradientDrawable().apply {
        setColor(Palette.SURFACE_2)
        val r = dp(24).toFloat()
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        setStroke(dp(1), Palette.BORDER)
    }

    fun gap(h: Int) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(h)) }

    fun hgap(w: Int) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(dp(w), 1) }

    fun lpWrap(topDp: Int = 0) = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(topDp) }

    fun lp(topDp: Int = 0) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(topDp) }

    companion object {
        fun initials(label: String): String {
            val words = label.split(" ", "·").map { it.trim() }.filter { it.isNotEmpty() }
            return when {
                words.isEmpty() -> "?"
                words.size == 1 -> words[0].take(2).uppercase()
                else -> (words[0].take(1) + words[1].take(1)).uppercase()
            }
        }
    }
}

private class CenterCropBitmapDrawable(
    private val bmp: Bitmap,
    private val scrimColor: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val scrimPaint = Paint().apply { color = scrimColor }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty || bmp.width <= 0 || bmp.height <= 0) return
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val vw = b.width().toFloat()
        val vh = b.height().toFloat()
        val scale = maxOf(vw / bw, vh / bh)
        val dx = b.left + (vw - bw * scale) / 2f
        val dy = b.top + (vh - bh * scale) / 2f
        val dst = RectF(dx, dy, dx + bw * scale, dy + bh * scale)
        canvas.save()
        canvas.clipRect(b)
        canvas.drawBitmap(bmp, null, dst, paint)
        canvas.drawRect(b, scrimPaint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(cf: ColorFilter?) {
        paint.colorFilter = cf
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
