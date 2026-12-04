package com.spotifyhome

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var titleTv: TextView
    private lateinit var homeScroll: ScrollView
    private lateinit var homeBox: LinearLayout
    private lateinit var searchPage: LinearLayout
    private lateinit var searchBox: LinearLayout
    private lateinit var searchEt: EditText
    private lateinit var libPage: LinearLayout
    private lateinit var libBox: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var miniArt: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniSub: TextView
    private lateinit var miniPlay: ImageButton
    private lateinit var miniBar: Bar
    private lateinit var player: PlayerView
    private lateinit var drawer: Drawer
    private val navIcons = ArrayList<ImageButton>()
    private val navLabels = ArrayList<TextView>()

    private var overlay: View? = null
    private var tab = 0
    private var libSel = 0
    private var resumed = false
    private var homeAt = 0L
    private var lastHome = 0L
    private var setupRoot: View? = null
    private var setupBox: LinearLayout? = null

    private val pick: (Item) -> Unit = { Api.play(this, it) }

    private val tick = object : Runnable {
        override fun run() {
            if (!resumed) return
            updateProgress()
            if (Now.playing) Api.main.postDelayed(this, 1000)
        }
    }

    private val poller = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (Now.controller == null && Store.loggedIn) Now.poll()
            Api.main.postDelayed(this, 8000)
        }
    }

    // ------------------------------------------------------------------ ciclo de vida
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Api.init(this)
        Img.init(this)
        buildUi()
        setContentView(root)
        Now.onChange = { onNow() }
        handleIntent(intent)
        lastHome = SystemClock.elapsedRealtime()
        if (Store.direct && Store.setupDone && intent.hasCategory(Intent.CATEGORY_HOME)) openSpotify()
        if (!Store.setupDone) root.post { showSetup() }
        loadHome()
        loadLib()
        onNow()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        Now.onChange = { onNow() }
        Now.ensure(this)
        onNow()
        if (overlay != null && overlay === setupRoot) renderSetup()
        Api.main.removeCallbacks(poller)
        Api.main.postDelayed(poller, 800)
        if (System.currentTimeMillis() - homeAt > 10 * 60_000L && Store.loggedIn) loadHome()
    }

    override fun onPause() {
        resumed = false
        Api.main.removeCallbacks(tick)
        Api.main.removeCallbacks(poller)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleIntent(intent)) return
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            // botão Home: volta à interface principal; no modo direto abre o Spotify,
            // exceto em toque duplo (dois Home em menos de 1,5 s), que mostra o launcher.
            val now = SystemClock.elapsedRealtime()
            val quick = now - lastHome < 1500
            lastHome = now
            hide(false)
            selectTab(0)
            homeScroll.scrollTo(0, 0)
            if (Store.direct && Store.setupDone && !quick) openSpotify()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        player.build()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            overlay != null -> hide(true)
            tab != 0 -> selectTab(0)
            else -> { /* launcher: não fecha */ }
        }
    }

    private fun handleIntent(i: Intent?): Boolean {
        val u = i?.data ?: return false
        if (u.scheme != "spotifyhome") return false
        Auth.handleRedirect(u) { ok ->
            toast(if (ok) "Conectado ao Spotify" else "Não foi possível entrar no Spotify")
            if (ok) {
                loadHome()
                loadLib()
                Now.poll()
            }
        }
        return true
    }

    // ------------------------------------------------------------------ construção da UI
    private fun buildUi() {
        root = FrameLayout(this)
        root.setBackgroundColor(Col.BG)

        val shell = LinearLayout(this)
        shell.orientation = LinearLayout.VERTICAL
        shell.fitsSystemWindows = true

        // cabeçalho
        val head = LinearLayout(this)
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(16), dp(4), dp(4), 0)
        titleTv = tv("Início", 24f, Col.TXT, true)
        head.addView(titleTv, LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(icon(R.drawable.ic_bell, 44, Col.SUB, 11).also { it.setOnClickListener { expandNotifications() } })
        head.addView(icon(R.drawable.ic_apps, 44, Col.SUB, 11).also { it.setOnClickListener { showDrawer() } })
        head.addView(icon(R.drawable.ic_tune, 44, Col.SUB, 11).also { it.setOnClickListener { showSettings() } })
        shell.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        // páginas
        val pages = FrameLayout(this)

        homeScroll = ScrollView(this)
        homeScroll.isVerticalScrollBarEnabled = false
        homeBox = LinearLayout(this)
        homeBox.orientation = LinearLayout.VERTICAL
        homeBox.setPadding(0, 0, 0, dp(16))
        homeScroll.addView(homeBox)
        pages.addView(homeScroll, FrameLayout.LayoutParams(MATCH, MATCH))

        searchPage = LinearLayout(this)
        searchPage.orientation = LinearLayout.VERTICAL
        searchEt = field("O que você quer ouvir?")
        searchEt.imeOptions = EditorInfo.IME_ACTION_SEARCH
        searchEt.setOnEditorActionListener { _, action, ev ->
            if (action == EditorInfo.IME_ACTION_SEARCH ||
                (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN)
            ) {
                doSearch()
                true
            } else false
        }
        searchPage.addView(searchEt, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = dp(16)
            rightMargin = dp(16)
            topMargin = dp(8)
            bottomMargin = dp(4)
        })
        val searchScroll = ScrollView(this)
        searchScroll.isVerticalScrollBarEnabled = false
        searchBox = LinearLayout(this)
        searchBox.orientation = LinearLayout.VERTICAL
        searchScroll.addView(searchBox)
        searchPage.addView(searchScroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        searchPage.visibility = View.GONE
        pages.addView(searchPage, FrameLayout.LayoutParams(MATCH, MATCH))

        libPage = LinearLayout(this)
        libPage.orientation = LinearLayout.VERTICAL
        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false
        chips = LinearLayout(this)
        chips.setPadding(dp(16), dp(8), dp(8), dp(8))
        chipScroll.addView(chips)
        libPage.addView(chipScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        val libScroll = ScrollView(this)
        libScroll.isVerticalScrollBarEnabled = false
        libBox = LinearLayout(this)
        libBox.orientation = LinearLayout.VERTICAL
        libScroll.addView(libBox)
        libPage.addView(libScroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        libPage.visibility = View.GONE
        pages.addView(libPage, FrameLayout.LayoutParams(MATCH, MATCH))
        buildChips()

        shell.addView(pages, LinearLayout.LayoutParams(MATCH, 0, 1f))
        shell.addView(buildMini(), LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = dp(8)
            rightMargin = dp(8)
            topMargin = dp(4)
            bottomMargin = dp(4)
        })
        shell.addView(buildNav(), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(shell, FrameLayout.LayoutParams(MATCH, MATCH))

        player = PlayerView(this, { hide(true) }, { openListenerSettings() })
        drawer = Drawer(this) { hide(true) }
        selectTab(0)
    }

    private fun buildMini(): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = roundBg(Col.CARD, dp(8).toFloat())
        box.clipRound(false, dp(8).toFloat())

        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(8), dp(8), dp(4), dp(8))
        miniArt = ImageView(this)
        miniArt.setBackgroundColor(Col.BG)
        miniArt.scaleType = ImageView.ScaleType.CENTER_CROP
        miniArt.clipRound(false, dp(4).toFloat())
        r.addView(miniArt, LinearLayout.LayoutParams(dp(44), dp(44)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, dp(8), 0)
        miniTitle = tv("Nada tocando", 14f, Col.TXT, true, 1)
        miniSub = tv("", 12f, Col.SUB, false, 1).apply { setPadding(0, dp(3), 0, 0) }
        col.addView(miniTitle)
        col.addView(miniSub)
        r.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        miniPlay = icon(R.drawable.ic_play, 48, Col.TXT, 10)
        miniPlay.setOnClickListener { Now.toggle() }
        r.addView(miniPlay)
        box.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))

        miniBar = Bar(this)
        box.addView(miniBar, LinearLayout.LayoutParams(MATCH, dp(2)))
        box.setOnClickListener { showPlayer() }
        return box
    }

    private fun buildNav(): View {
        val nav = LinearLayout(this)
        nav.setBackgroundColor(Col.SURF)
        val defs = listOf(
            Pair(R.drawable.ic_home, "Início"),
            Pair(R.drawable.ic_search, "Buscar"),
            Pair(R.drawable.ic_library, "Biblioteca")
        )
        defs.forEachIndexed { i, d ->
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL
            item.setPadding(0, dp(8), 0, dp(8))
            item.background = ripple(false)
            val ic = ImageButton(this)
            ic.setImageResource(d.first)
            ic.setBackgroundColor(0)
            ic.isClickable = false
            ic.isFocusable = false
            ic.scaleType = ImageView.ScaleType.FIT_CENTER
            item.addView(ic, LinearLayout.LayoutParams(dp(24), dp(24)))
            val lb = tv(d.second, 11f, Col.SUB, true)
            lb.setPadding(0, dp(4), 0, 0)
            item.addView(lb)
            item.setOnClickListener { selectTab(i) }
            navIcons.add(ic)
            navLabels.add(lb)
            nav.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        return nav
    }

    private fun buildChips() {
        chips.removeAllViews()
        val names = listOf("Playlists", "Álbuns", "Artistas", "Recentes")
        names.forEachIndexed { i, n ->
            val sel = i == libSel
            val t = tv(n, 13f, if (sel) android.graphics.Color.BLACK else Col.TXT, true)
            t.setPadding(dp(16), dp(8), dp(16), dp(8))
            t.background = roundBg(if (sel) Col.GREEN else Col.CARD, dp(20).toFloat())
            t.setOnClickListener {
                libSel = i
                buildChips()
                loadLib()
            }
            chips.addView(t, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(8) })
        }
    }

    private fun selectTab(i: Int) {
        tab = i
        homeScroll.visibility = if (i == 0) View.VISIBLE else View.GONE
        searchPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        libPage.visibility = if (i == 2) View.VISIBLE else View.GONE
        titleTv.text = when (i) {
            0 -> greeting()
            1 -> "Buscar"
            else -> "Sua Biblioteca"
        }
        for (k in navIcons.indices) {
            val c = if (k == i) Col.TXT else Col.SUB
            navIcons[k].setColorFilter(c)
            navLabels[k].setTextColor(c)
        }
        if (i != 1) hideKb()
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            h < 5 -> "Boa madrugada"
            h < 12 -> "Bom dia"
            h < 18 -> "Boa tarde"
            else -> "Boa noite"
        }
    }

    // ------------------------------------------------------------------ conteúdo
    private fun loginHero(): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(32), dp(24), dp(16))
        box.addView(tv("Seu celular, agora um player de música", 22f, Col.TXT, true))
        box.addView(
            tv(
                "Entre com sua conta Spotify para ver playlists, álbuns, artistas e o que você ouviu recentemente.",
                14f, Col.SUB
            ).apply { setPadding(0, dp(12), 0, dp(24)) }
        )
        box.addView(btn("Entrar com Spotify") { startLogin() })
        box.addView(btn("Abrir o Spotify", false) { openSpotify() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(12) })
        box.addView(
            tv(
                "O login é opcional: sem ele, o launcher abre o app do Spotify e controla a reprodução (capa, barra e botões).",
                12f, Col.SUB
            ).apply { setPadding(0, dp(16), 0, 0) }
        )
        return box
    }

    private fun startLogin() {
        if (Store.clientId.isBlank()) {
            toast("Informe o Client ID do Spotify nos ajustes")
            showSettings()
            return
        }
        Auth.start(this)
    }

    private fun loadHome() {
        homeAt = System.currentTimeMillis()
        homeBox.removeAllViews()
        if (!Store.loggedIn) {
            homeBox.addView(loginHero())
            return
        }
        section("Tocadas recentemente") { Api.recent(it) }
        section("Suas playlists") { Api.playlists(it) }
        section("Álbuns salvos") { Api.albums(it) }
        section("Artistas que você segue") { Api.followed(it) }
        section("Mais ouvidas por você") { Api.topTracks(it) }
        section("Seus artistas favoritos") { Api.topArtists(it) }
    }

    private fun section(title: String, loader: ((List<Item>) -> Unit) -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.visibility = View.GONE
        homeBox.addView(box)
        loader { items ->
            box.removeAllViews()
            if (items.isEmpty()) {
                box.visibility = View.GONE
            } else {
                box.visibility = View.VISIBLE
                box.addView(header(title))
                box.addView(hRow(items, pick))
            }
        }
    }

    private fun loadLib() {
        libBox.removeAllViews()
        if (!Store.loggedIn) {
            libBox.addView(loginHero())
            return
        }
        val sel = libSel
        val cb: (List<Item>) -> Unit = cb@{ items ->
            if (sel != libSel) return@cb
            libBox.removeAllViews()
            if (items.isEmpty()) {
                libBox.addView(note("Nada por aqui ainda."))
            } else {
                for (item in items) libBox.addView(row(item, pick))
            }
        }
        when (sel) {
            0 -> Api.playlists(cb)
            1 -> Api.albums(cb)
            2 -> Api.followed(cb)
            else -> Api.recent(cb)
        }
    }

    private fun doSearch() {
        val q = searchEt.text.toString().trim()
        if (q.isEmpty()) return
        hideKb()
        if (!Store.loggedIn) {
            toast("Entre na sua conta Spotify primeiro")
            return
        }
        searchBox.removeAllViews()
        searchBox.addView(note("Buscando…"))
        Api.search(q) { r ->
            searchBox.removeAllViews()
            if (r == null) {
                searchBox.addView(note("Falha na busca. Verifique a conexão e o login."))
            } else {
                val groups = listOf(
                    Pair("Músicas", r.tracks), Pair("Artistas", r.artists),
                    Pair("Álbuns", r.albums), Pair("Playlists", r.playlists)
                )
                var any = false
                for (g in groups) {
                    if (g.second.isEmpty()) continue
                    any = true
                    searchBox.addView(header(g.first))
                    for (it in g.second) searchBox.addView(row(it, pick))
                }
                if (!any) searchBox.addView(note("Nenhum resultado para \"$q\"."))
            }
        }
    }

    // ------------------------------------------------------------------ player
    private fun onNow() {
        miniTitle.text = if (Now.has) Now.title else "Nada tocando"
        miniSub.text = if (Now.has) Now.artist else "Escolha algo para começar"
        Img.now(miniArt, dp(44))
        miniPlay.setImageResource(if (Now.playing) R.drawable.ic_pause else R.drawable.ic_play)
        if (overlay === player) player.refresh()
        Api.main.removeCallbacks(tick)
        updateProgress()
        if (resumed && Now.playing) Api.main.postDelayed(tick, 1000)
    }

    private fun updateProgress() {
        miniBar.frac = if (Now.duration > 0) Now.position().toFloat() / Now.duration else 0f
        if (overlay === player) player.progress()
    }

    // ------------------------------------------------------------------ overlays
    private fun show(v: View) {
        if (overlay != null) hide(false)
        if (v.parent != null) {
            v.animate().cancel()
            root.removeView(v)
        }
        overlay = v
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.translationY = resources.displayMetrics.heightPixels.toFloat()
        v.animate().translationY(0f).setDuration(220).start()
    }

    private fun hide(animate: Boolean) {
        val v = overlay ?: return
        overlay = null
        hideKb()
        if (animate) {
            v.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(180)
                .withEndAction { if (overlay !== v) root.removeView(v) }.start()
        } else {
            v.animate().cancel()
            root.removeView(v)
        }
    }

    private fun showPlayer() {
        player.refresh()
        show(player)
    }

    private fun showDrawer() {
        drawer.reload()
        show(drawer)
    }

    private fun showSettings() {
        val sv = ScrollView(this)
        sv.isClickable = true
        sv.fitsSystemWindows = true
        sv.setBackgroundColor(Col.BG)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(4), dp(16), dp(24))
        sv.addView(box)

        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(tv("Ajustes", 22f, Col.TXT, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(icon(R.drawable.ic_close, 48, Col.TXT, 12).also { it.setOnClickListener { hide(true) } })
        box.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        // conta
        box.addView(header("Conta Spotify").apply { setPadding(0, dp(16), 0, dp(8)) })
        box.addView(tv(if (Store.loggedIn) "Conectado" else "Desconectado", 14f, if (Store.loggedIn) Col.GREEN else Col.SUB))
        val cid = field("Client ID do app Spotify")
        cid.setText(Store.clientId)
        box.addView(cid, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })
        box.addView(
            tv("Redirect URI a cadastrar no Spotify Dashboard:  ${Auth.REDIRECT}", 12f, Col.SUB)
                .apply { setPadding(0, dp(8), 0, dp(12)) }
        )
        box.addView(btn(if (Store.loggedIn) "Sair da conta" else "Salvar e entrar", Store.loggedIn.not()) {
            if (Store.loggedIn) {
                Store.logout()
                Now.poll()
                toast("Você saiu da conta")
                loadHome()
                loadLib()
                hide(true)
            } else {
                Store.clientId = cid.text.toString()
                hide(false)
                startLogin()
            }
        })
        if (Store.loggedIn) {
            box.addView(
                btn("Salvar Client ID", false) {
                    Store.clientId = cid.text.toString()
                    toast("Client ID salvo")
                },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
            )
        }

        // launcher e sistema
        box.addView(header("Launcher e sistema").apply { setPadding(0, dp(24), 0, dp(8)) })
        val access = if (Now.hasAccess(this)) "ativo" else "inativo"
        val rows = listOf(
            Pair("Abrir o Spotify ao apertar Home: ${if (Store.direct) "ligado" else "desligado"}", {
                Store.direct = !Store.direct
                hide(false)
                showSettings()
            }),
            Pair("Assistente de configuração", {
                hide(false)
                showSetup()
            }),
            Pair("Definir como launcher padrão", { pickHome() }),
            Pair("Controles de mídia — acesso a notificações ($access)", { openListenerSettings() }),
            Pair("Configurações do Android", { openSystem(Settings.ACTION_SETTINGS) }),
            Pair("Abrir o app do Spotify", { openSpotify() }),
            Pair("Atualizar conteúdo", {
                Api.clearCache()
                loadHome()
                loadLib()
                toast("Atualizando…")
            }),
            Pair("Limpar cache de imagens", {
                Img.clear()
                toast("Cache limpo")
            })
        )
        for (r in rows) {
            box.addView(
                btn(r.first, false) { r.second() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) }
            )
        }
        box.addView(
            tv(
                "Premium: tocar um item escolhido aqui (play remoto) exige Spotify Premium. Sem Premium, o item abre no app " +
                    "do Spotify e os controles, a capa e a barra continuam funcionando pelo launcher.",
                12f, Col.SUB
            ).apply { setPadding(0, dp(12), 0, 0) }
        )
        show(sv)
    }

    // ------------------------------------------------------------------ assistente
    private fun isDefaultHome(): Boolean {
        val ri = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
        )
        return ri?.activityInfo?.packageName == packageName
    }

    private fun showSetup() {
        val sv = ScrollView(this)
        sv.isClickable = true
        sv.fitsSystemWindows = true
        sv.setBackgroundColor(Col.BG)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(16), dp(16), dp(24))
        sv.addView(box)
        setupRoot = sv
        setupBox = box
        renderSetup()
        show(sv)
    }

    private fun renderSetup() {
        val box = setupBox ?: return
        box.removeAllViews()
        box.addView(tv("Vamos configurar", 26f, Col.TXT, true))
        box.addView(
            tv("Três passos rápidos para o celular virar um player dedicado ao Spotify.", 14f, Col.SUB)
                .apply { setPadding(0, dp(8), 0, dp(16)) }
        )

        setupStep(
            box, "1. Launcher padrão",
            "Faz este app ser a tela inicial do aparelho. Escolha \"Spotify Home\" e marque como padrão.",
            isDefaultHome(), "Definir agora", "Pronto: é o launcher padrão"
        ) { pickHome() }

        setupStep(
            box, "2. Controles de mídia",
            "Libera capa, nome, barra de progresso e botões do Spotify no launcher (funciona sem Premium). Ative \"Spotify Home\" na lista.",
            Now.hasAccess(this), "Abrir configuração", "Pronto: acesso liberado"
        ) { openListenerSettings() }

        setupStep(
            box, "3. Conta Spotify (opcional)",
            "Libera Início, busca e biblioteca dentro do launcher. Exige o Client ID do app e, pelas regras da Spotify, Premium na conta do dono do app.",
            Store.loggedIn, if (Store.clientId.isBlank()) "Informar Client ID" else "Entrar",
            "Pronto: conectado"
        ) {
            if (Store.clientId.isBlank()) {
                hide(false)
                showSettings()
            } else {
                Auth.start(this)
            }
        }

        box.addView(
            btn("Concluir") {
                Store.setupDone = true
                hide(true)
                toast("Tudo pronto. Aperte Home para abrir o Spotify.")
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
        )
        box.addView(
            tv("Dá para refazer isto depois em Ajustes → Assistente de configuração.", 12f, Col.SUB)
                .apply { setPadding(0, dp(12), 0, 0) }
        )
    }

    private fun setupStep(
        box: LinearLayout, title: String, desc: String, done: Boolean,
        action: String, doneText: String, onClick: () -> Unit
    ) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(16), dp(16), dp(16))
        card.background = roundBg(Col.CARD, dp(12).toFloat())
        card.addView(tv(title, 16f, Col.TXT, true))
        card.addView(tv(desc, 13f, Col.SUB).apply { setPadding(0, dp(6), 0, dp(12)) })
        if (done) {
            card.addView(tv("\u2713 $doneText", 14f, Col.GREEN, true))
        } else {
            card.addView(btn(action, true) { onClick() })
        }
        box.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
    }

    // ------------------------------------------------------------------ sistema
    private fun pickHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    if (rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                        toast("Já é o launcher padrão")
                    } else {
                        startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 7)
                    }
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            openSystem(Settings.ACTION_SETTINGS)
        }
    }

    private fun openListenerSettings() {
        openSystem("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
        toast("Ative \"Spotify Home\" na lista")
    }

    private fun openSystem(action: String) {
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            toast("Não foi possível abrir")
        }
    }

    private fun openSpotify() {
        val i = packageManager.getLaunchIntentForPackage(Now.SPOTIFY)
        if (i != null) startActivity(i) else toast("Spotify não instalado")
    }

    private fun expandNotifications() {
        try {
            val sb = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        } catch (e: Throwable) {
            toast("Deslize a barra de status para ver as notificações")
        }
    }

    private fun hideKb() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(root.windowToken, 0)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
