package com.spotifyhome

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Gaveta de aplicativos discreta: grade com filtro. Toque abre; toque longo abre as informações do app. */
class Drawer(ctx: Context, private val onClose: () -> Unit) : FrameLayout(ctx) {

    class App(val label: String, val pkg: String, val cls: String, val ri: ResolveInfo)

    private val pm = ctx.packageManager
    private var all: List<App> = emptyList()
    private var shown: List<App> = emptyList()
    private val icons = LruCache<String, Drawable>(150)
    private val grid = GridView(ctx)
    private val search = ctx.field("Buscar aplicativo")

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(p: Int): Any = shown[p]
        override fun getItemId(p: Int) = p.toLong()

        override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
            val c = parent.context
            val a = shown[p]
            val v: LinearLayout
            if (cv is LinearLayout) {
                v = cv
            } else {
                v = LinearLayout(c)
                v.orientation = LinearLayout.VERTICAL
                v.gravity = Gravity.CENTER_HORIZONTAL
                v.setPadding(c.dp(4), c.dp(10), c.dp(4), c.dp(10))
                v.addView(ImageView(c), LinearLayout.LayoutParams(c.dp(48), c.dp(48)))
                val label = c.tv("", 11f, Col.TXT, false, 1)
                label.gravity = Gravity.CENTER
                label.setPadding(0, c.dp(6), 0, 0)
                v.addView(label, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            val key = a.pkg + "/" + a.cls
            var d = icons.get(key)
            if (d == null) {
                d = a.ri.loadIcon(pm)
                icons.put(key, d)
            }
            (v.getChildAt(0) as ImageView).setImageDrawable(d)
            (v.getChildAt(1) as TextView).text = a.label
            return v
        }
    }

    init {
        isClickable = true
        fitsSystemWindows = true
        setBackgroundColor(Col.BG)
        val c = ctx
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL

        val top = LinearLayout(c)
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(c.dp(16), c.dp(4), c.dp(4), c.dp(4))
        top.addView(c.tv("Aplicativos", 22f, Col.TXT, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        val close = c.icon(R.drawable.ic_close, 48, Col.TXT, 12)
        close.setOnClickListener { onClose() }
        top.addView(close)
        col.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        col.addView(search, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = c.dp(16)
            rightMargin = c.dp(16)
            bottomMargin = c.dp(8)
        })
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filter(s?.toString() ?: "")
            }
        })

        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = c.dp(84)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = null
        grid.setPadding(c.dp(8), 0, c.dp(8), 0)
        grid.clipToPadding = false
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, p, _ -> launch(shown[p]) }
        grid.setOnItemLongClickListener { _, _, p, _ ->
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + shown[p].pkg))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                onClose()
            } catch (e: Exception) {
            }
            true
        }
        col.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
        addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    fun reload() {
        search.setText("")
        val ownPkg = context.packageName
        Api.bg {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != ownPkg }
                .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.activityInfo.name, it) }
                .sortedBy { it.label.lowercase() }
            Api.main.post {
                all = list
                filter(search.text.toString())
            }
        }
    }

    private fun filter(q: String) {
        val s = q.trim().lowercase()
        shown = if (s.isEmpty()) all else all.filter { it.label.lowercase().contains(s) }
        adapter.notifyDataSetChanged()
    }

    private fun launch(a: App) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(a.pkg, a.cls)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
            onClose()
        } catch (e: Exception) {
        }
    }
}
