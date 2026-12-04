package com.spotifyhome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Player em tela cheia (retrato e paisagem). */
class PlayerView(
    ctx: Context,
    private val onClose: () -> Unit,
    private val onAccess: () -> Unit
) : FrameLayout(ctx) {

    private lateinit var art: ImageView
    private lateinit var titleTv: TextView
    private lateinit var artistTv: TextView
    private lateinit var bar: Bar
    private lateinit var tPos: TextView
    private lateinit var tDur: TextView
    private lateinit var btnPlay: ImageButton
    private lateinit var hint: TextView
    private var artSize = 0
    private var tinted: Bitmap? = null

    init {
        isClickable = true
        fitsSystemWindows = true
        setBackgroundColor(Col.BG)
        build()
    }

    fun build() {
        removeAllViews()
        val c = context
        val dm = resources.displayMetrics
        val land = dm.widthPixels > dm.heightPixels
        artSize = if (land) minOf(dm.heightPixels - c.dp(120), (dm.widthPixels * 0.42f).toInt())
        else minOf(dm.widthPixels - c.dp(48), (dm.heightPixels * 0.42f).toInt())
        tinted = null

        val page = LinearLayout(c)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(c.dp(24), c.dp(8), c.dp(24), c.dp(16))

        val top = LinearLayout(c)
        top.gravity = Gravity.CENTER_VERTICAL
        val down = c.icon(R.drawable.ic_down, 48, Col.TXT, 10)
        down.setOnClickListener { onClose() }
        top.addView(down)
        val head = c.tv("Tocando agora", 13f, Col.TXT, true)
        head.gravity = Gravity.CENTER
        top.addView(head, LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(View(c), LinearLayout.LayoutParams(c.dp(48), c.dp(48)))
        page.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        art = ImageView(c)
        art.setBackgroundColor(Col.CARD)
        art.scaleType = ImageView.ScaleType.CENTER_CROP
        art.clipRound(false, c.dp(8).toFloat())

        val info = buildInfo(c)

        if (land) {
            val rowL = LinearLayout(c)
            rowL.gravity = Gravity.CENTER_VERTICAL
            rowL.addView(art, LinearLayout.LayoutParams(artSize, artSize))
            val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
            lp.leftMargin = c.dp(24)
            rowL.addView(info, lp)
            page.addView(rowL, LinearLayout.LayoutParams(MATCH, 0, 1f))
        } else {
            val holder = FrameLayout(c)
            holder.addView(art, FrameLayout.LayoutParams(artSize, artSize, Gravity.CENTER))
            page.addView(holder, LinearLayout.LayoutParams(MATCH, 0, 1f))
            page.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
        refresh()
    }

    private fun buildInfo(c: Context): LinearLayout {
        val info = LinearLayout(c)
        info.orientation = LinearLayout.VERTICAL

        titleTv = c.tv("", 22f, Col.TXT, true, 1).apply { setPadding(0, c.dp(16), 0, 0) }
        artistTv = c.tv("", 16f, Col.SUB, false, 1).apply { setPadding(0, c.dp(4), 0, c.dp(16)) }
        info.addView(titleTv)
        info.addView(artistTv)

        bar = Bar(c)
        bar.seekable = true
        bar.onSeek = { f -> if (Now.duration > 0) Now.seek((f * Now.duration).toLong()) }
        info.addView(bar, LinearLayout.LayoutParams(MATCH, c.dp(24)))

        val times = LinearLayout(c)
        tPos = c.tv("0:00", 12f, Col.SUB)
        tDur = c.tv("0:00", 12f, Col.SUB)
        times.addView(tPos, LinearLayout.LayoutParams(0, WRAP, 1f))
        times.addView(tDur)
        info.addView(times, LinearLayout.LayoutParams(MATCH, WRAP))

        val controls = LinearLayout(c)
        controls.gravity = Gravity.CENTER
        controls.setPadding(0, c.dp(12), 0, c.dp(4))
        val prev = c.icon(R.drawable.ic_prev, 64, Col.TXT, 16)
        prev.setOnClickListener { Now.prev() }
        btnPlay = c.icon(R.drawable.ic_play, 76, Color.BLACK, 20)
        btnPlay.background = roundBg(Col.TXT, c.dp(76).toFloat())
        btnPlay.setOnClickListener { Now.toggle() }
        val next = c.icon(R.drawable.ic_next, 64, Col.TXT, 16)
        next.setOnClickListener { Now.next() }
        controls.addView(prev)
        controls.addView(btnPlay, LinearLayout.LayoutParams(c.dp(76), c.dp(76)).apply {
            leftMargin = c.dp(20)
            rightMargin = c.dp(20)
        })
        controls.addView(next)
        info.addView(controls, LinearLayout.LayoutParams(MATCH, WRAP))

        hint = c.tv("Ativar controle completo (acesso a notificações)", 12f, Col.GREEN, true)
        hint.gravity = Gravity.CENTER
        hint.setPadding(0, c.dp(12), 0, c.dp(8))
        hint.setOnClickListener { onAccess() }
        info.addView(hint, LinearLayout.LayoutParams(MATCH, WRAP))
        return info
    }

    fun refresh() {
        titleTv.text = if (Now.has) Now.title else "Nada tocando"
        artistTv.text = if (Now.has) Now.artist else "Escolha algo na Home"
        Img.now(art, artSize) { b -> tint(b) }
        btnPlay.setImageResource(if (Now.playing) R.drawable.ic_pause else R.drawable.ic_play)
        tDur.text = fmt(Now.duration)
        hint.visibility = if (Now.controller == null && !Now.hasAccess(context)) View.VISIBLE else View.GONE
        progress()
    }

    fun progress() {
        if (bar.dragging) return
        val pos = Now.position()
        bar.frac = if (Now.duration > 0) pos.toFloat() / Now.duration else 0f
        tPos.text = fmt(pos)
    }

    private fun tint(b: Bitmap) {
        if (tinted === b) return
        tinted = b
        val px = Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0)
        val hsv = FloatArray(3)
        Color.colorToHSV(px, hsv)
        hsv[2] = minOf(hsv[2], 0.45f)
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.HSVToColor(hsv), Col.BG))
    }
}
