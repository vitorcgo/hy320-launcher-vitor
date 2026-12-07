package dev.hy320.launcher

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.hy320.launcher.SideMenu.Row
import dev.hy320.launcher.ui.Backdrop
import dev.hy320.launcher.ui.Style
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var grid: RecyclerView
    private lateinit var adapter: HomeAdapter
    private lateinit var menu: SideMenu
    private val loader = Executors.newSingleThreadExecutor()

    private var apps: List<AppEntry> = emptyList()
    private var shortcuts: List<AppEntry> = emptyList()
    private var firstLoad = true

    /** Fundo em tamanho de tela (a imagem anterior é liberada ao trocar). */
    @Volatile private var wallpaperFull: Bitmap? = null

    /** Um app foi aberto: reorganiza os Recentes quando o launcher sair da tela. */
    private var recentsChanged = false

    /** Item que tinha foco antes de abrir um menu (e a fileira onde estava). */
    private var focusAfterMenu: String? = null
    private var focusAfterMenuRow = -1
    private var menuBack: (() -> Unit)? = null
    private var menuTitle: String? = null

    // Recarrega a lista quando um app é instalado, removido ou atualizado
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            root.removeCallbacks(reloadSoon)
            root.postDelayed(reloadSoon, RELOAD_DEBOUNCE_MS)
        }
    }
    private val reloadSoon = Runnable { reload() }

    // Pendrive (ou o armazenamento interno, no boot) montado: busca imagens novas
    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = importImages()
    }

    /**
     * Trabalho fora da thread de tela; ignorado se o launcher já foi fechado.
     * Um erro aqui (pendrive removido no meio, serviço do sistema reiniciando)
     * só vai para o log: num launcher, travar vira tela preta em loop.
     */
    private fun background(task: () -> Unit) {
        try {
            loader.execute {
                try {
                    task()
                } catch (e: Exception) {
                    Log.e(TAG, "Falha em tarefa de fundo", e)
                }
            }
        } catch (e: RejectedExecutionException) {
            Log.d(TAG, "Launcher fechado: tarefa ignorada")
        }
    }

    private val wallpaperRender = Runnable { loadWallpaper() }

    /** Tentativas restantes de ler a imagem do usuário enquanto o armazenamento monta. */
    @Volatile private var wallpaperRetries = WALLPAPER_RETRIES
    private val wallpaperRetry = Runnable { loadWallpaper(retrying = true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        prefs.applyToStyle()
        root = findViewById(R.id.root)
        menu = SideMenu(findViewById(R.id.overlay), ::onMenuClosed)

        adapter = HomeAdapter(::open, ::showAppOptions)
        adapter.tileSize = tileSizeFromPrefs()
        grid = findViewById(R.id.grid)
        grid.layoutManager = GridLayoutManager(this, adapter.tileSize.columns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) =
                    if (adapter.getItemViewType(position) == HomeAdapter.TYPE_TILE) 1 else spanCount
            }
        }
        grid.adapter = adapter
        grid.itemAnimator = null
        // A lista ocupa a tela toda: mudar o conteúdo não muda o tamanho dela
        grid.setHasFixedSize(true)
        // Guarda mais cartões já montados ao rolar para cima e para baixo
        grid.setItemViewCacheSize(24)

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        registerReceiver(mediaReceiver, IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply { addDataScheme("file") })
        loadWallpaper()
        reload()
        importImages()
    }

    // ---------- Recuperação do foco de janela ----------

    private var isResumedNow = false
    private var lastFocusRefreshAt = 0L

    /**
     * Na tela, mas sem foco de janela: todas as teclas seriam descartadas pelo
     * sistema. Acontece quando o Filtro do controle liga enquanto a janela abre.
     * Abre e fecha uma janela invisível para recuperar (no máximo 1x a cada 10 s).
     */
    private val focusCheck = Runnable {
        val now = SystemClock.uptimeMillis()
        if (isResumedNow && !hasWindowFocus() && now - lastFocusRefreshAt > 10_000) {
            lastFocusRefreshAt = now
            Log.w(TAG, "Launcher na tela sem foco de janela: recuperando")
            startActivity(Intent(this, FocusRefreshActivity::class.java))
            overridePendingTransition(0, 0)
        }
    }

    private fun scheduleFocusCheck(delayMs: Long) {
        root.removeCallbacks(focusCheck)
        root.postDelayed(focusCheck, delayMs)
    }

    override fun onResume() {
        super.onResume()
        isResumedNow = true
        // A saudação depende da hora do dia
        adapter.items.indexOfFirst { it is HomeItem.Hero }.takeIf { it >= 0 }?.let(adapter::notifyItemChanged)
        KeyFilterService.onConnected = { scheduleFocusCheck(700) }
        scheduleFocusCheck(1500)
    }

    override fun onPause() {
        isResumedNow = false
        KeyFilterService.onConnected = null
        root.removeCallbacks(focusCheck)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) root.removeCallbacks(focusCheck)
    }

    /**
     * O launcher saiu da tela (um app abriu): atualiza os Recentes agora, sem o
     * usuário ver a lista se rearrumar. Ao voltar, o foco fica no app que foi aberto.
     */
    override fun onStop() {
        super.onStop()
        if (recentsChanged) {
            recentsChanged = false
            val lastOpened = prefs.recents.firstOrNull()
            rebuild()
            grid.scrollToPosition(0)
            lastOpened?.let { focusKey(it) }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        unregisterReceiver(mediaReceiver)
        root.removeCallbacks(reloadSoon)
        root.removeCallbacks(wallpaperRender)
        root.removeCallbacks(wallpaperRetry)
        loader.shutdownNow()
        super.onDestroy()
    }

    /** Botão Home com o launcher já aberto: fecha menus e volta ao início. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Intent.ACTION_MAIN == intent.action && intent.hasCategory(Intent.CATEGORY_HOME)) {
            focusAfterMenu = null
            menu.close()
            focusDefault()
        }
    }

    @Deprecated("Mantido para Android 11")
    override fun onBackPressed() {
        // Na tela inicial, "Voltar" só fecha menus
        if (menu.isOpen) menuBack?.invoke() ?: menu.close()
    }

    // ---------- Filtros do controle ----------

    /**
     * Descarta setas que chegaram atrasadas. Quando o sistema trava, as teclas
     * ficam numa fila e são entregues de uma vez; sem este filtro, o foco
     * "dispara" vários ícones. Uma tecla normal chega em poucos milissegundos.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && isDpad(event.keyCode)) {
            val age = SystemClock.uptimeMillis() - event.eventTime
            if (age > STALE_KEY_MS) {
                Log.d(TAG, "Tecla atrasada descartada: ${KeyEvent.keyCodeToString(event.keyCode)} (${age} ms)")
                return true
            }
            if (event.repeatCount > 0 && !acceptRepeat(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Repetições automáticas do Android (tecla "segurada"). Quando o "soltou"
     * do controle chega atrasado, o sistema gera repetições falsas a cada 50 ms.
     * Só aceita repetição após segurar de verdade, e num ritmo controlado.
     */
    private var lastRepeatAt = 0L

    private fun acceptRepeat(event: KeyEvent): Boolean {
        val held = event.eventTime - event.downTime
        if (held < HOLD_BEFORE_REPEAT_MS) {
            Log.d(TAG, "Repetição falsa descartada: ${KeyEvent.keyCodeToString(event.keyCode)} (${held} ms segurada)")
            return false
        }
        if (event.eventTime - lastRepeatAt < REPEAT_INTERVAL_MS) return false
        lastRepeatAt = event.eventTime
        return true
    }

    /**
     * Tecla do controle sob o símbolo de transmitir (cast). O firmware a chama
     * de KEYCODE_PRJ_FOCUS_DN, com um código próprio (289), e em alguns
     * aparelhos ela não faz nada. Aqui abre a entrada HDMI. O sistema fica com
     * o "apertou", então a ação vai no "soltou". Num firmware sem essa tecla, o
     * nome dá KEYCODE_UNKNOWN e nada muda. (Ideia do projeto ReHY320.)
     */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (HDMI_KEY != KeyEvent.KEYCODE_UNKNOWN && keyCode == HDMI_KEY && !menu.isOpen) {
            val intent = AppRepository.hdmiIntent(packageManager)
            if (intent != null) {
                open(AppEntry(AppRepository.KEY_INPUTS, getString(R.string.inputs), null,
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), isShortcut = true))
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    /** Botão Menu do controle: opções do app focado (ou fecha o menu aberto). */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (menu.isOpen) menu.close() else focusedEntry()?.let(::showAppOptions)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---------- Fundo ----------

    /** Desenha o fundo (tema + foto) fora da thread de tela e o põe na janela. */
    private fun loadWallpaper(retrying: Boolean = false) {
        val theme = prefs.theme
        val photo = prefs.wallpaper
        val intensity = prefs.photoIntensity
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        root.removeCallbacks(wallpaperRetry)
        if (!retrying) wallpaperRetries = WALLPAPER_RETRIES
        background {
            var image = Backdrop.render(applicationContext, theme, photo, intensity, w, h)
            // Imagem ainda ilegível (armazenamento montando no boot): mostra só o tema
            // por enquanto e tenta de novo daqui a pouco
            if (image == null) {
                if (wallpaperRetries > 0) {
                    wallpaperRetries--
                    root.postDelayed(wallpaperRetry, WALLPAPER_RETRY_MS)
                    if (retrying) return@background
                }
                image = Backdrop.render(applicationContext, theme, "", intensity, w, h)!!
            } else if (retrying) {
                Log.i(TAG, "Imagem de fundo carregada após o armazenamento montar")
            }
            val full = image
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                val previous = wallpaperFull
                wallpaperFull = full
                // Fundo da própria janela: evita pintar a tela inteira duas vezes por quadro
                window.setBackgroundDrawable(BitmapDrawable(resources, full).apply { isFilterBitmap = true })
                // Libera a imagem anterior (e sua textura na GPU) quando a tela já usa a nova
                if (previous != null && previous !== full) {
                    root.postDelayed({ if (wallpaperFull !== previous) previous.recycle() }, 1000)
                }
            }
        }
    }

    /** Copia imagens novas do pendrive e avisa quantas chegaram. */
    private fun importImages() {
        background {
            val copied = WallpaperImport.run(applicationContext)
            if (copied == 0) return@background
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                toast(getString(R.string.images_imported, copied))
                if (menu.isOpen && menuTitle == getString(R.string.set_own_images)) showOwnImages()
            }
        }
    }

    /** Aplica ajustes visuais na hora (prévia ao vivo atrás do menu). */
    private fun applyStyle() {
        prefs.applyToStyle()
        adapter.notifyDataSetChanged()
    }

    /** Refaz o fundo quando o usuário para de trocar a opção (evita trabalho a cada tecla). */
    private fun renderWallpaperSoon() {
        root.removeCallbacks(wallpaperRender)
        root.postDelayed(wallpaperRender, 250)
    }

    private fun tileSizeFromPrefs() = TileSize.values()[prefs.iconSize.coerceIn(0, TileSize.values().size - 1)]

    /** Novo tamanho de ícones: muda as colunas e recria os blocos com as novas medidas. */
    private fun applyTileSize() {
        val size = tileSizeFromPrefs()
        if (size == adapter.tileSize) return
        adapter.tileSize = size
        (grid.layoutManager as GridLayoutManager).spanCount = size.columns
        grid.adapter = adapter
    }

    // ---------- Dados ----------

    private fun reload() {
        background {
            val loadedApps = AppRepository.load(applicationContext)
            val loadedShortcuts = AppRepository.shortcuts(applicationContext)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                apps = loadedApps
                shortcuts = loadedShortcuts
                val focusedKey = focusedEntry()?.key
                val focusedRow = focusedRow()
                rebuild()
                when {
                    firstLoad -> focusDefault()
                    focusedKey != null && !menu.isOpen -> focusKey(focusedKey, focusedRow)
                }
                firstLoad = false
            }
        }
    }

    /** Monta a página: topo, destaque, atalhos, fileiras e a grade de apps. */
    private fun rebuild() {
        val byKey = apps.associateBy { it.key }
        val hidden = prefs.hidden
        val favorites = prefs.favorites.mapNotNull { byKey[it] }
        val favoriteKeys = favorites.map { it.key }.toSet()
        val others = apps.filter { it.key !in favoriteKeys && it.key !in hidden }
        val recents = prefs.recents.filter { it !in hidden }.mapNotNull { byKey[it] }

        val items = mutableListOf<HomeItem>(HomeItem.Top, HomeItem.Hero(heroPrimary(recents), heroSecondary()))
        if (shortcuts.isNotEmpty()) items += HomeItem.Shortcuts(shortcuts)
        if (prefs.showRecents && recents.isNotEmpty()) {
            items += HomeItem.Shelf(SHELF_RECENTS, getString(R.string.section_recents), recents)
        }
        // Fileira de favoritos desligada: os favoritos vêm primeiro na grade, na ordem escolhida
        val gridApps = if (prefs.showFavorites) {
            items += HomeItem.Shelf(SHELF_FAVORITES, getString(R.string.section_favorites), favorites,
                emptyHint = getString(R.string.dock_empty))
            others
        } else {
            favorites + others
        }
        if (gridApps.isNotEmpty()) {
            items += HomeItem.Header(getString(R.string.section_apps))
            gridApps.mapTo(items) { HomeItem.Tile(it) }
        }
        adapter.submit(items)
    }

    /** Botão principal do destaque: continuar o último app, ou ir para a lista de apps. */
    private fun heroPrimary(recents: List<AppEntry>): AppEntry {
        val last = recents.firstOrNull()
        return if (last != null) {
            last.copy(label = getString(R.string.hero_continue, last.label))
        } else {
            AppEntry(AppRepository.KEY_ALL_APPS, getString(R.string.hero_all_apps), null, null, isShortcut = true)
        }
    }

    private fun heroSecondary() =
        AppEntry(HERO_CUSTOMIZE, getString(R.string.hero_customize), null, null, isShortcut = true)

    // ---------- Foco ----------

    /** O mesmo que currentFocus, lido direto da árvore de telas. */
    private fun focusedView(): View? = window.decorView.findFocus()

    private fun focusedEntry(): AppEntry? = focusedView()?.tag as? AppEntry

    /**
     * Posição, na lista principal, da fileira que tem o foco. O mesmo app pode
     * estar no botão "Continuar", na fileira de Recentes e na grade: a
     * fileira diz qual deles era.
     */
    private fun focusedRow(): Int {
        val focused = focusedView() ?: return -1
        val item = grid.findContainingItemView(focused) ?: return -1
        return grid.getChildAdapterPosition(item)
    }

    /** O botão principal do destaque, no alto da tela. */
    private fun focusDefault() {
        val hero = adapter.items.firstOrNull { it is HomeItem.Hero } as? HomeItem.Hero ?: return
        grid.scrollToPosition(0)
        focusKey(hero.primary.key)
    }

    /** O primeiro app da grade (botão "Ver aplicativos"). */
    private fun focusFirstApp() {
        val key = adapter.items.firstNotNullOfOrNull { (it as? HomeItem.Tile)?.entry?.key } ?: return
        focusKey(key)
    }

    /**
     * Dá foco ao item com esta chave, esperando a lista terminar de se montar.
     * [row]: procura primeiro nessa fileira (o mesmo app pode aparecer em mais de uma).
     */
    private fun focusKey(key: String, row: Int = -1, retry: Boolean = true) {
        afterLayout {
            val inRow = row.takeIf { it >= 0 }?.let { grid.findViewHolderForAdapterPosition(it)?.itemView }
            val view = inRow?.let { findTile(it, key) } ?: if (row >= 0 && retry) null else findTile(grid, key)
            if (view != null) {
                view.requestFocus()
            } else if (retry) {
                val pos = row.takeIf { it >= 0 && it < adapter.itemCount } ?: adapter.positionOf(key)
                if (pos >= 0) {
                    grid.scrollToPosition(pos)
                    focusKey(key, row, retry = false)
                }
            }
        }
    }

    private fun findTile(view: View, key: String): View? {
        if ((view.tag as? AppEntry)?.key == key) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findTile(view.getChildAt(i), key)?.let { return it }
        }
        return null
    }

    private fun afterLayout(action: () -> Unit) {
        if (!grid.isLayoutRequested) {
            grid.post(action)
            return
        }
        grid.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                grid.viewTreeObserver.removeOnGlobalLayoutListener(this)
                action()
            }
        })
    }

    // ---------- Ações ----------

    private fun open(entry: AppEntry) {
        when (entry.key) {
            AppRepository.KEY_CUSTOMIZE, HERO_CUSTOMIZE -> return showCustomize()
            AppRepository.KEY_PICTURE -> return showPicture()
            AppRepository.KEY_ALL_APPS -> return focusFirstApp()
        }
        val intent = entry.intent ?: return
        try {
            startActivity(intent)
            if (!entry.isShortcut) {
                prefs.recordLaunch(entry.key)
                recentsChanged = true
            }
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.open_failed, entry.label))
        } catch (e: SecurityException) {
            toast(getString(R.string.open_failed, entry.label))
        }
    }

    // ---------- Menus ----------

    private fun openMenu(title: String, rows: List<Row>, focusIndex: Int = 0, back: (() -> Unit)? = null) {
        if (!menu.isOpen) {
            focusAfterMenu = focusedEntry()?.key
            focusAfterMenuRow = focusedRow()
            grid.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        menuBack = back
        menuTitle = title
        menu.show(title, rows, focusIndex)
    }

    private fun onMenuClosed() {
        menuBack = null
        grid.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        focusAfterMenu?.let { focusKey(it, focusAfterMenuRow) } ?: focusDefault()
    }

    private fun showAppOptions(focused: AppEntry) {
        if (focused.isShortcut) return
        // O botão "Continuar" do destaque leva outro nome: usa o do app
        val entry = apps.firstOrNull { it.key == focused.key } ?: focused
        val pkg = entry.key
        val favorites = prefs.favorites
        val rows = mutableListOf<Row>()
        if (pkg in favorites) {
            rows += Row.Action(getString(R.string.opt_remove_favorite)) { prefs.toggleFavorite(pkg); rebuild() }
            if (favorites.first() != pkg) {
                rows += Row.Action(getString(R.string.opt_move_left)) { prefs.moveFavorite(pkg, -1); rebuild() }
            }
            if (favorites.last() != pkg) {
                rows += Row.Action(getString(R.string.opt_move_right)) { prefs.moveFavorite(pkg, +1); rebuild() }
            }
        } else {
            rows += Row.Action(getString(R.string.opt_add_favorite)) { prefs.toggleFavorite(pkg); rebuild() }
        }
        rows += Row.Action(getString(R.string.opt_hide)) {
            prefs.hide(pkg)
            focusAfterMenu = null
            rebuild()
            toast(getString(R.string.hidden_toast, entry.label))
        }
        rows += Row.Action(getString(R.string.opt_app_info)) {
            // isShortcut = true: abrir a tela de informações não conta como uso do app nos Recentes
            open(entry.copy(
                intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                isShortcut = true,
            ))
        }
        openMenu(entry.label, rows)
    }

    /** Linha do Personalizar que estava em foco ao entrar num submenu (para voltar a ela). */
    private var customizeIndex = 0

    private fun showCustomize(focusIndex: Int = 0) {
        importImages()
        val themes = Backdrop.themes()
        val themeIndex = themes.indexOfFirst { it.id == prefs.theme }.coerceAtLeast(0)
        val offOn = listOf(getString(R.string.off), getString(R.string.on))
        val rows = mutableListOf<Row>()
        // Submenus guardam a posição da própria linha para o "Voltar"
        fun submenu(label: String, show: () -> Unit) {
            val index = rows.size
            rows += Row.Action(label, closeAfter = false) {
                customizeIndex = index
                show()
            }
        }
        rows += Row.Choice(getString(R.string.set_theme), themes.map { it.name }, themeIndex) {
            prefs.theme = themes[it].id
            applyStyle()
            renderWallpaperSoon()
        }
        submenu(getString(R.string.set_own_images)) { showOwnImages() }
        rows += Row.Choice(
            getString(R.string.set_photo_intensity),
            listOf(getString(R.string.intensity_low), getString(R.string.intensity_medium), getString(R.string.intensity_high)),
            prefs.photoIntensity,
        ) {
            prefs.photoIntensity = it
            renderWallpaperSoon()
        }
        rows += Row.Choice(getString(R.string.set_accent), Style.accents.map { it.name },
            Style.accents.indexOf(Style.accent(prefs.accent))) {
            prefs.accent = Style.accents[it].id
            applyStyle()
        }
        rows += Row.Choice(
            getString(R.string.set_animations),
            listOf(getString(R.string.anim_off), getString(R.string.anim_reduced), getString(R.string.anim_full)),
            prefs.animations,
        ) {
            prefs.animations = it
            applyStyle()
        }
        rows += Row.Choice(
            getString(R.string.set_icon_size),
            listOf(getString(R.string.size_large), getString(R.string.size_medium),
                getString(R.string.size_small), getString(R.string.size_minimum)),
            prefs.iconSize,
        ) {
            prefs.iconSize = it
            applyTileSize()
        }
        rows += Row.Choice(getString(R.string.set_show_recents), offOn, if (prefs.showRecents) 1 else 0) {
            prefs.showRecents = it == 1
            rebuild()
        }
        rows += Row.Choice(getString(R.string.set_show_favorites), offOn, if (prefs.showFavorites) 1 else 0) {
            prefs.showFavorites = it == 1
            rebuild()
        }
        rows += Row.Choice(getString(R.string.set_filter), offOn, if (prefs.filterEnabled) 1 else 0) {
            prefs.filterEnabled = it == 1
            FilterGuard.sync(this)
        }
        submenu(getString(R.string.picture)) { showPicture(fromCustomize = true) }
        submenu("${getString(R.string.set_hidden)} (${prefs.hidden.size})") { showHidden() }
        submenu(getString(R.string.set_about)) { showAbout() }
        openMenu(getString(R.string.customize), rows, focusIndex)
    }

    private fun backToCustomize() = showCustomize(customizeIndex)

    /**
     * Brilho, contraste, saturação, matiz e temperatura de cor do projetor.
     * Cada mudança vale na hora. Sem o serviço de imagem, avisa.
     */
    private fun showPicture(fromCustomize: Boolean = false) {
        val back: (() -> Unit)? = if (fromCustomize) ::backToCustomize else null
        val rows = mutableListOf<Row>()
        if (!Picture.available) {
            rows += Row.Info(getString(R.string.picture_unavailable))
        } else {
            val levels = (0..100 step 5).toList()
            fun level(label: Int, id: Int) {
                val current = Picture.get(id, Picture.DEFAULT_LEVEL).coerceIn(0, 100)
                rows += Row.Choice(getString(label), levels.map { "$it" }, levels.indexOf(current - current % 5)) {
                    Picture.set(id, levels[it])
                }
            }
            level(R.string.picture_brightness, Picture.BRIGHTNESS)
            level(R.string.picture_contrast, Picture.CONTRAST)
            level(R.string.picture_saturation, Picture.SATURATION)
            level(R.string.picture_hue, Picture.HUE)
            val temps = listOf(getString(R.string.temp_0), getString(R.string.temp_1), getString(R.string.temp_2))
            val temp = Picture.get(Picture.COLOUR_TEMPERATURE, Picture.DEFAULT_TEMPERATURE)
                .coerceIn(0, Picture.MOST_TEMPERATURE)
            rows += Row.Choice(getString(R.string.picture_temperature), temps, temp) {
                Picture.set(Picture.COLOUR_TEMPERATURE, it.coerceAtMost(Picture.MOST_TEMPERATURE))
            }
            rows += Row.Action(getString(R.string.picture_reset), closeAfter = false) {
                for (id in listOf(Picture.BRIGHTNESS, Picture.CONTRAST, Picture.SATURATION, Picture.HUE)) {
                    Picture.set(id, Picture.DEFAULT_LEVEL)
                }
                Picture.set(Picture.COLOUR_TEMPERATURE, Picture.DEFAULT_TEMPERATURE)
                showPicture(fromCustomize)
            }
        }
        if (back != null) rows += Row.Action(getString(R.string.back), closeAfter = false) { back() }
        openMenu(getString(R.string.picture), rows, back = back)
    }

    private fun showHidden() {
        val hiddenApps = apps.filter { it.key in prefs.hidden }
        val rows = mutableListOf<Row>()
        if (hiddenApps.isEmpty()) rows += Row.Info(getString(R.string.hidden_none))
        hiddenApps.mapTo(rows) { app ->
            Row.Action(getString(R.string.hidden_show, app.label), closeAfter = false) {
                prefs.hidden = prefs.hidden - app.key
                rebuild()
                showHidden()
            }
        }
        rows += Row.Action(getString(R.string.back), closeAfter = false) { backToCustomize() }
        openMenu(getString(R.string.set_hidden), rows, back = ::backToCustomize)
    }

    /**
     * Fundos: a foto do casal, só o tema ou as imagens do usuário. OK aplica
     * (✓ marca o atual). A lista é lida na hora, então imagens novas aparecem sozinhas.
     */
    private fun showOwnImages() {
        // Pega imagens postas no pendrive depois de conectado (ao copiar, a lista se refaz)
        importImages()
        val granted = checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val images = Backdrop.userImages(this)
        val current = prefs.wallpaper
        val rows = mutableListOf<Row>()
        fun choice(label: String, id: String) {
            val mark = if (id == current) "✓  " else ""
            rows += Row.Action("$mark$label", closeAfter = false) {
                prefs.wallpaper = id
                loadWallpaper()
                showOwnImages()
            }
        }
        choice(getString(R.string.images_couple), Backdrop.COUPLE_PHOTO)
        choice(getString(R.string.images_off), "")
        if (!granted) {
            rows += Row.Action(getString(R.string.images_permission), closeAfter = false) {
                requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), REQUEST_IMAGES)
            }
        }
        if (images.isEmpty()) rows += Row.Info(getString(R.string.images_none))
        images.forEach { choice(it.name, it.id) }
        rows += Row.Action(getString(R.string.images_help), closeAfter = false) { showImagesHelp() }
        rows += Row.Action(getString(R.string.back), closeAfter = false) { backToCustomize() }
        // Foco na opção em uso
        val focus = rows.indexOfFirst { it is Row.Action && it.label.startsWith("✓") }.takeIf { it >= 0 } ?: 0
        openMenu(getString(R.string.set_own_images), rows, focus, back = ::backToCustomize)
    }

    private fun showImagesHelp() {
        val rows = listOf(
            Row.Info(getString(R.string.images_help_1)),
            Row.Info(getString(R.string.images_help_usb)),
            Row.Action(getString(R.string.back), closeAfter = false) { showOwnImages() },
        )
        openMenu(getString(R.string.images_help_title), rows, back = { showOwnImages() })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_IMAGES && menu.isOpen) showOwnImages()
    }

    private fun showAbout() {
        val filterOn = FilterGuard.isEnabled(this)
        val rows = listOf(
            Row.Info(getString(R.string.about_author)),
            Row.Info(getString(R.string.about_made_with)),
            Row.Info(getString(R.string.about_version, BuildConfig.VERSION_NAME)),
            Row.Info(getString(R.string.about_filter,
                getString(if (filterOn) R.string.filter_on else R.string.filter_off))),
            Row.Info(getString(R.string.about_credits)),
            Row.Action(getString(R.string.back), closeAfter = false) { backToCustomize() },
        )
        openMenu(getString(R.string.set_about), rows, back = ::backToCustomize)
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun isDpad(keyCode: Int) = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
        else -> false
    }

    private companion object {
        const val TAG = "HY320Launcher"
        const val STALE_KEY_MS = 200L
        const val HOLD_BEFORE_REPEAT_MS = 700L
        const val REPEAT_INTERVAL_MS = 150L
        const val REQUEST_IMAGES = 1
        const val SHELF_FAVORITES = "shelf:favorites"
        const val SHELF_RECENTS = "shelf:recents"
        const val HERO_CUSTOMIZE = "__hero_customize__"

        // Instalar ou atualizar um app gera 2 ou 3 avisos seguidos
        const val RELOAD_DEBOUNCE_MS = 400L

        /** Tecla "cast" do controle do HY320 (KEYCODE_UNKNOWN em outros firmwares). */
        val HDMI_KEY = KeyEvent.keyCodeFromString("KEYCODE_PRJ_FOCUS_DN")

        // Imagem do usuário ilegível no boot: tenta a cada 2 s por até 1 min
        const val WALLPAPER_RETRIES = 30
        const val WALLPAPER_RETRY_MS = 2000L
    }
}
