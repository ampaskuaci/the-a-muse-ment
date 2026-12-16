package id.nanda.musehub

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Warna mengikuti tema gelap-ungu Muse Talk supaya seluruh aplikasi senada. */
object Palette {
    val BG = Color.parseColor("#06070D")
    val SURFACE = Color.parseColor("#151823")
    val SURFACE_2 = Color.parseColor("#1D2130")
    val BORDER = Color.parseColor("#1FFFFFFF")
    val TEXT = Color.parseColor("#F5F6FA")
    val TEXT_2 = Color.parseColor("#C2C7D6")
    val MUTED = Color.parseColor("#8A90A6")
    val BRAND = Color.parseColor("#8B5CF6")
    val BRAND_2 = Color.parseColor("#6D28D9")
    val BRAND_TEXT = Color.parseColor("#C4B5FD")
    val BRAND_SOFT = Color.parseColor("#2E8B5CF6")
    val OK = Color.parseColor("#6EE7B7")
    val OK_SOFT = Color.parseColor("#2910B981")
    val WARN = Color.parseColor("#FCD34D")
    val WARN_SOFT = Color.parseColor("#29F59E0B")
    val DANGER = Color.parseColor("#FCA5A5")
    val DANGER_SOFT = Color.parseColor("#29EF4444")
    val NEUTRAL_SOFT = Color.parseColor("#14FFFFFF")
    val BADGE = Color.parseColor("#EF4444")

    val AVATARS = listOf(
        intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#6D28D9")),
        intArrayOf(Color.parseColor("#14B8A6"), Color.parseColor("#0F766E")),
        intArrayOf(Color.parseColor("#EC4899"), Color.parseColor("#BE185D")),
        intArrayOf(Color.parseColor("#F59E0B"), Color.parseColor("#B45309")),
        intArrayOf(Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8")),
        intArrayOf(Color.parseColor("#22C55E"), Color.parseColor("#15803D"))
    )
}

/** Pembuat komponen tampilan kecil tanpa XML. */
class Ui(private val ctx: Context) {

    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    fun gradient(colors: IntArray, radiusDp: Int, oval: Boolean = false) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            if (oval) shape = GradientDrawable.OVAL else cornerRadius = dp(radiusDp).toFloat()
        }

    fun ripple(view: View, radiusDp: Int) {
        view.foreground = RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#26FFFFFF")), null, rounded(Color.WHITE, radiusDp)
        )
        view.isClickable = true
    }

    fun text(s: String, sizeSp: Float, color: Int = Palette.TEXT, bold: Boolean = false, lines: Int = 0) =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (lines > 0) {
                maxLines = lines
                ellipsize = TextUtils.TruncateAt.END
            }
            includeFontPadding = false
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    fun column(padH: Int = 0, padV: Int = 0) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
    }

    fun row() = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun card(onClick: (() -> Unit)? = null) = column(16, 14).apply {
        background = rounded(Palette.SURFACE, 20, Palette.BORDER)
        if (onClick != null) {
            ripple(this, 20)
            setOnClickListener { onClick() }
        }
    }

    fun chip(s: String, fg: Int, bg: Int) = text(s, 11.5f, fg, bold = true).apply {
        background = rounded(bg, 99)
        setPadding(dp(9), dp(4), dp(9), dp(4))
    }

    fun avatar(label: String, seed: Int, sizeDp: Int = 44, textSp: Float = 15f) =
        text(initials(label), textSp, Color.WHITE, bold = true).apply {
        gravity = Gravity.CENTER
        background = gradient(Palette.AVATARS[Math.floorMod(seed, Palette.AVATARS.size)], 0, oval = true)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun primaryButton(s: String, onClick: () -> Unit) = text(s, 15f, Color.WHITE, bold = true).apply {
        gravity = Gravity.CENTER
        background = gradient(intArrayOf(Palette.BRAND, Palette.BRAND_2), 16)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        ripple(this, 16)
        setOnClickListener { onClick() }
    }

    fun smallButton(s: String, onClick: () -> Unit) = text(s, 12.5f, Palette.BRAND_TEXT, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(Palette.BRAND_SOFT, 99, Color.parseColor("#668B5CF6"))
        setPadding(dp(12), dp(7), dp(12), dp(7))
        ripple(this, 99)
        setOnClickListener { onClick() }
    }

    fun banner(s: String, fg: Int, bg: Int) = text(s, 13f, fg).apply {
        background = rounded(bg, 14)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    fun section(s: String) = text(s.uppercase(), 11.5f, Palette.MUTED, bold = true).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), dp(22), 0, dp(8))
    }

    /** Baris pengaturan: judul, nilai, dan panah. */
    fun settingRow(title: String, value: String, onClick: () -> Unit) = row().apply {
        background = rounded(Palette.SURFACE, 16, Palette.BORDER)
        setPadding(dp(16), dp(14), dp(14), dp(14))
        ripple(this, 16)
        setOnClickListener { onClick() }
        val col = column()
        col.addView(text(title, 14f, Palette.TEXT, bold = true))
        col.addView(text(value, 12.5f, Palette.MUTED, lines = 2).apply { setPadding(0, dp(4), 0, 0) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(text("›", 22f, Palette.MUTED))
    }

    /** Baris pengaturan dengan sakelar. */
    fun toggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) = row().apply {
        background = rounded(Palette.SURFACE, 16, Palette.BORDER)
        setPadding(dp(16), dp(14), dp(12), dp(14))
        val col = column()
        col.addView(text(title, 14f, Palette.TEXT, bold = true))
        col.addView(text(desc, 12.5f, Palette.MUTED).apply { setPadding(0, dp(4), dp(8), 0) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val sw = Switch(ctx).apply {
            isChecked = checked
            thumbTintList = ColorStateList(states, intArrayOf(Palette.BRAND, Palette.TEXT_2))
            trackTintList = ColorStateList(states, intArrayOf(Color.parseColor("#998B5CF6"), Color.parseColor("#33FFFFFF")))
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        addView(sw)
        ripple(this, 16)
        setOnClickListener { sw.toggle() }
    }

    fun statTile(
        value: String,
        caption: String,
        accent: Int,
        selected: Boolean = false,
        onClick: (() -> Unit)? = null
    ) = column(14, 12).apply {
        background = rounded(
            if (selected) Palette.SURFACE_2 else Palette.SURFACE, 18,
            if (selected) Color.parseColor("#998B5CF6") else Palette.BORDER
        )
        addView(text(value, 24f, accent, bold = true))
        addView(text(caption, 12f, Palette.MUTED).apply { setPadding(0, dp(4), 0, 0) })
        if (onClick != null) {
            ripple(this, 18)
            setOnClickListener { onClick() }
        }
    }

    /** Tombol titik tiga di kartu. */
    fun moreButton(onClick: () -> Unit) = text("⋮", 22f, Palette.TEXT_2, bold = true).apply {
        gravity = Gravity.CENTER
        minimumWidth = dp(44)
        minimumHeight = dp(44)
        setPadding(dp(10), dp(8), dp(6), dp(8))
        ripple(this, 99)
        setOnClickListener { onClick() }
    }

    /** Satu langkah di panduan awal. */
    fun stepRow(number: Int, title: String, desc: String, done: Boolean, onClick: () -> Unit) = row().apply {
        setPadding(0, dp(10), 0, dp(10))
        addView(
            text(if (done) "✓" else "$number", 13f, if (done) Palette.BG else Palette.BRAND_TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(if (done) Palette.OK else Palette.BRAND_SOFT, 99)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
        )
        val col = column(12, 0)
        col.addView(text(title, 14f, if (done) Palette.MUTED else Palette.TEXT, bold = true))
        col.addView(text(desc, 12.5f, Palette.MUTED).apply { setPadding(0, dp(3), 0, 0) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (!done) {
            addView(text("›", 22f, Palette.MUTED))
            ripple(this, 12)
            setOnClickListener { onClick() }
        }
    }

    /** Latar lembar menu dari bawah: sudut atas membulat. */
    fun sheetBackground() = GradientDrawable().apply {
        setColor(Palette.SURFACE)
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
