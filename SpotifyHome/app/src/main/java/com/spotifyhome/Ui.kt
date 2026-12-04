package com.spotifyhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

object Col {
    val BG = 0xFF121212.toInt()
    val SURF = 0xFF181818.toInt()
    val CARD = 0xFF2A2A2A.toInt()
    val GREEN = 0xFF1DB954.toInt()
    val TXT = 0xFFFFFFFF.toInt()
    val SUB = 0xFFB3B3B3.toInt()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

fun roundBg(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

fun View.clipRound(circle: Boolean, radius: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val r = if (circle) minOf(view.width, view.height) / 2f else radius
            outline.setRoundRect(0, 0, view.width, view.height, r)
        }
    }
    clipToOutline = true
}

fun Context.ripple(borderless: Boolean): Drawable? {
    val tv = TypedValue()
    val attr = if (borderless) android.R.attr.selectableItemBackgroundBorderless
    else android.R.attr.selectableItemBackground
    theme.resolveAttribute(attr, tv, true)
    return getDrawable(tv.resourceId)
}

fun Context.tv(text: CharSequence, sp: Float = 14f, color: Int = Col.TXT, bold: Boolean = false, lines: Int = 0): TextView =
    TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (lines > 0) {
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
        }
        includeFontPadding = false
    }

fun Context.icon(res: Int, sizeDp: Int = 48, tint: Int = Col.TXT, padDp: Int = 12): ImageButton =
    ImageButton(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        background = ripple(true)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val p = dp(padDp)
        setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

fun Context.btn(text: String, filled: Boolean = true, onClick: () -> Unit): TextView =
    tv(text, 14f, if (filled) Color.BLACK else Col.TXT, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(14), dp(24), dp(14))
        background = roundBg(if (filled) Col.GREEN else Col.CARD, dp(30).toFloat())
        setOnClickListener { onClick() }
    }

fun Context.field(hint: String): EditText =
    EditText(this).apply {
        setHint(hint)
        setHintTextColor(Col.SUB)
        setTextColor(Col.TXT)
        textSize = 15f
        setSingleLine(true)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = roundBg(Col.CARD, dp(8).toFloat())
    }

fun Context.header(text: String): TextView =
    tv(text, 20f, Col.TXT, true).apply { setPadding(dp(16), dp(24), dp(16), dp(12)) }

fun Context.note(text: String): TextView =
    tv(text, 14f, Col.SUB).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }

/** Cartão vertical (capa + título + subtítulo) para as fileiras horizontais da Home. */
fun Context.card(item: Item, sizeDp: Int, onClick: (Item) -> Unit): View {
    val w = dp(sizeDp)
    val box = LinearLayout(this)
    box.orientation = LinearLayout.VERTICAL
    box.layoutParams = LinearLayout.LayoutParams(w, WRAP).apply { rightMargin = dp(12) }
    val iv = ImageView(this)
    iv.setBackgroundColor(Col.CARD)
    iv.scaleType = ImageView.ScaleType.CENTER_CROP
    iv.layoutParams = LinearLayout.LayoutParams(w, w)
    iv.clipRound(item.type == "artist", dp(6).toFloat())
    Img.load(iv, item.img, w)
    box.addView(iv)
    box.addView(tv(item.title, 13f, Col.TXT, true, 1).apply { setPadding(0, dp(8), 0, 0) })
    box.addView(tv(item.sub, 12f, Col.SUB, false, 1).apply { setPadding(0, dp(2), 0, 0) })
    box.setOnClickListener { onClick(item) }
    return box
}

/** Linha de lista (capa 52dp + título + subtítulo). */
fun Context.row(item: Item, onClick: (Item) -> Unit): View {
    val box = LinearLayout(this)
    box.orientation = LinearLayout.HORIZONTAL
    box.gravity = Gravity.CENTER_VERTICAL
    box.setPadding(dp(16), dp(6), dp(16), dp(6))
    box.background = ripple(false)
    val size = dp(52)
    val iv = ImageView(this)
    iv.setBackgroundColor(Col.CARD)
    iv.scaleType = ImageView.ScaleType.CENTER_CROP
    iv.clipRound(item.type == "artist", dp(4).toFloat())
    Img.load(iv, item.img, size)
    box.addView(iv, LinearLayout.LayoutParams(size, size))
    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(dp(12), 0, 0, 0)
    col.addView(tv(item.title, 15f, Col.TXT, false, 1))
    col.addView(tv(item.sub, 13f, Col.SUB, false, 1).apply { setPadding(0, dp(3), 0, 0) })
    box.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
    box.setOnClickListener { onClick(item) }
    return box
}

fun Context.hRow(items: List<Item>, onClick: (Item) -> Unit): View {
    val sv = HorizontalScrollView(this)
    sv.isHorizontalScrollBarEnabled = false
    sv.overScrollMode = View.OVER_SCROLL_NEVER
    val inner = LinearLayout(this)
    inner.setPadding(dp(16), 0, dp(4), 0)
    for (it in items.take(20)) inner.addView(card(it, 140, onClick))
    sv.addView(inner)
    return sv
}

/** Barra de progresso desenhada à mão (barata). Com seekable=true vira controle deslizante. */
class Bar(c: Context) : View(c) {
    var frac = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var seekable = false
    var onSeek: ((Float) -> Unit)? = null
    var dragging = false
        private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val t = if (seekable) context.dp(4).toFloat() else h
        val top = (h - t) / 2f
        p.color = 0x40FFFFFF
        cv.drawRoundRect(0f, top, w, top + t, t / 2f, t / 2f, p)
        p.color = Col.TXT
        cv.drawRoundRect(0f, top, w * frac, top + t, t / 2f, t / 2f, p)
        if (seekable) cv.drawCircle(w * frac, h / 2f, context.dp(6).toFloat(), p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!seekable || width == 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                frac = e.x / width
            }
            MotionEvent.ACTION_MOVE -> frac = e.x / width
            MotionEvent.ACTION_UP -> {
                dragging = false
                frac = e.x / width
                onSeek?.invoke(frac)
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}
