package dev.hy320.launcher

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.hy320.launcher.ui.FocusCard
import dev.hy320.launcher.ui.Style
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class HomeItem {
    abstract val id: String

    /** Barra superior: marca, hora e data. */
    object Top : HomeItem() {
        override val id get() = "top"
    }

    /** Destaque: saudação e os dois botões principais. */
    data class Hero(val primary: AppEntry, val secondary: AppEntry) : HomeItem() {
        override val id get() = "hero"
    }

    /** Fileira de atalhos grandes (Configurações, Wi-Fi, Imagem...). */
    data class Shortcuts(val entries: List<AppEntry>) : HomeItem() {
        override val id get() = "shortcuts"
    }

    /**
     * Fileira com uma linha de apps (Recentes, Favoritos).
     * [emptyHint] aparece quando não há apps; null = a fileira some vazia.
     */
    data class Shelf(
        override val id: String,
        val title: String,
        val entries: List<AppEntry>,
        val emptyHint: String? = null,
    ) : HomeItem()

    data class Header(val title: String) : HomeItem() {
        override val id get() = "header:$title"
    }

    data class Tile(val entry: AppEntry) : HomeItem() {
        override val id get() = entry.key
    }
}

/**
 * Tamanho dos cartões de app: colunas da grade, altura da arte (cerca de 16:9)
 * e tamanho do nome.
 */
enum class TileSize(val columns: Int, val artDp: Int, val textSp: Float) {
    LARGE(5, 98, 14f),
    MEDIUM(6, 82, 13f),
    SMALL(7, 70, 12f),
    MINIMUM(8, 60, 11f),
    ;

    /** Largura dos cartões das fileiras (Recentes, Favoritos): um pouco maiores que os da grade. */
    val shelfWidthDp get() = artDp * 2
    val shelfArtDp get() = artDp * 9 / 8
}

/**
 * Página inicial em uma única lista vertical. Cada cartão focável guarda seu
 * [AppEntry] na tag, o que permite achar o item focado e devolver o foco.
 */
class HomeAdapter(
    private val onOpen: (AppEntry) -> Unit,
    private val onOptions: (AppEntry) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var items: List<HomeItem> = emptyList()
        private set

    /** Ao mudar, os cartões precisam ser recriados (reatribuir o adapter à lista). */
    var tileSize = TileSize.MEDIUM

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<HomeItem>) {
        items = list
        notifyDataSetChanged()
    }

    /** Posição na lista principal (apps de fileiras e botões ficam dentro dela). */
    fun positionOf(key: String) = items.indexOfFirst {
        when (it) {
            is HomeItem.Shelf -> it.entries.any { e -> e.key == key }
            is HomeItem.Shortcuts -> it.entries.any { e -> e.key == key }
            is HomeItem.Hero -> it.primary.key == key || it.secondary.key == key
            else -> it.id == key
        }
    }

    override fun getItemCount() = items.size

    override fun getItemId(position: Int) = items[position].id.hashCode().toLong()

    override fun getItemViewType(position: Int) = when (items[position]) {
        is HomeItem.Top -> TYPE_TOP
        is HomeItem.Hero -> TYPE_HERO
        is HomeItem.Shortcuts -> TYPE_SHORTCUTS
        is HomeItem.Shelf -> TYPE_SHELF
        is HomeItem.Header -> TYPE_HEADER
        is HomeItem.Tile -> TYPE_TILE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_TOP -> TopHolder(inflater.inflate(R.layout.item_top, parent, false))
            TYPE_HERO -> HeroHolder(inflater.inflate(R.layout.item_hero, parent, false))
            TYPE_SHORTCUTS -> ShortcutsHolder(inflater.inflate(R.layout.item_shortcuts, parent, false))
            TYPE_SHELF -> ShelfHolder(inflater.inflate(R.layout.item_shelf, parent, false))
            TYPE_HEADER -> object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_header, parent, false)) {}
            else -> TileHolder(inflateTile(parent, inShelf = false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is HomeItem.Top -> Unit
            is HomeItem.Hero -> (holder as HeroHolder).bind(item)
            is HomeItem.Shortcuts -> (holder as ShortcutsHolder).bind(item.entries)
            is HomeItem.Shelf -> (holder as ShelfHolder).bind(item)
            is HomeItem.Header -> (holder.itemView as TextView).text = item.title
            is HomeItem.Tile -> (holder as TileHolder).bind(item.entry)
        }
    }

    // ---------- Barra superior ----------

    class TopHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val date: TextView = view.findViewById(R.id.date)

        // Atualiza a data a cada minuto enquanto a barra está na tela (vira a meia-noite)
        private val tick = object : Runnable {
            override fun run() {
                date.text = today()
                date.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L)
            }
        }

        init {
            date.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    date.removeCallbacks(tick)
                    tick.run()
                }
                override fun onViewDetachedFromWindow(v: View) {
                    date.removeCallbacks(tick)
                }
            })
            date.text = today()
        }

        private companion object {
            // Sempre em português, mesmo com o sistema em inglês: "segunda-feira, 7 de dezembro"
            val PT_BR = Locale("pt", "BR")
            val FORMAT = SimpleDateFormat("EEEE, d 'de' MMMM", PT_BR)
            fun today(): String = FORMAT.format(Date())
        }
    }

    // ---------- Destaque ----------

    inner class HeroHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val greeting: TextView = view.findViewById(R.id.greeting)
        private val primary: FocusCard = view.findViewById(R.id.primary)
        private val primaryLabel: TextView = view.findViewById(R.id.primaryLabel)
        private val secondary: FocusCard = view.findViewById(R.id.secondary)
        private val secondaryLabel: TextView = view.findViewById(R.id.secondaryLabel)

        init {
            // Principal em vinho; o outro translúcido, branco no foco
            pill(primary, primaryLabel, Style.withAlpha(Style.WINE, 0xCC), Style.WINE, LIGHT_INK)
            pill(secondary, secondaryLabel, 0x33FFFFFF, 0xFFFFFFFF.toInt(), DARK_INK)
        }

        private fun pill(card: FocusCard, label: TextView, fill: Int, focusedFill: Int, focusedInk: Int) {
            card.fill = fill
            card.focusedFill = focusedFill
            card.shine = false
            card.onFocusLook = { focused ->
                label.setTextColor(if (focused) focusedInk else LIGHT_INK)
                label.setShadowLayer(if (focused && focusedInk == DARK_INK) 0f else 3f, 0f, 1f, 0x99000000.toInt())
            }
            card.setOnClickListener { (card.tag as? AppEntry)?.let(onOpen) }
        }

        fun bind(hero: HomeItem.Hero) {
            val context = itemView.context
            greeting.text = context.getString(when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
                in 5..11 -> R.string.hero_morning
                in 12..17 -> R.string.hero_afternoon
                else -> R.string.hero_night
            })
            primary.tag = hero.primary
            primaryLabel.text = "▶   ${hero.primary.label}"
            secondary.tag = hero.secondary
            secondaryLabel.text = hero.secondary.label
        }
    }

    // ---------- Atalhos ----------

    inner class ShortcutsHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val row = view as LinearLayout
        private var boundKeys: List<String>? = null

        fun bind(entries: List<AppEntry>) {
            // Mesmos atalhos: mantém os cartões (e o foco, se um deles estiver focado)
            val keys = entries.map { it.key }
            if (keys == boundKeys) {
                for (i in 0 until row.childCount) row.getChildAt(i).invalidate()
                return
            }
            boundKeys = keys
            row.removeAllViews()
            val inflater = LayoutInflater.from(itemView.context)
            for (entry in entries) {
                val card = inflater.inflate(R.layout.item_shortcut, row, false) as FocusCard
                card.findViewById<ImageView>(R.id.icon).setImageDrawable(entry.image)
                card.findViewById<TextView>(R.id.label).text = entry.label
                card.gradient = SHORTCUT_COLORS[entry.key] ?: DEFAULT_SHORTCUT_COLORS
                card.tag = entry
                card.contentDescription = entry.label
                card.setOnClickListener { onOpen(entry) }
                row.addView(card)
            }
        }
    }

    // ---------- Fileiras (Recentes, Favoritos) ----------

    inner class ShelfHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.shelfTitle)
        private val list: RecyclerView = view.findViewById(R.id.shelfList)
        private val empty: TextView = view.findViewById(R.id.empty)
        private val shelfAdapter = ShelfAdapter()

        init {
            list.layoutManager = LinearLayoutManager(view.context, LinearLayoutManager.HORIZONTAL, false)
            list.adapter = shelfAdapter
            list.itemAnimator = null
        }

        fun bind(shelf: HomeItem.Shelf) {
            title.text = shelf.title
            empty.text = shelf.emptyHint
            shelfAdapter.entries = shelf.entries
            shelfAdapter.notifyDataSetChanged()
            val isEmpty = shelf.entries.isEmpty()
            list.visibility = if (isEmpty) View.GONE else View.VISIBLE
            empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        }
    }

    private inner class ShelfAdapter : RecyclerView.Adapter<TileHolder>() {
        var entries: List<AppEntry> = emptyList()

        override fun getItemCount() = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = TileHolder(inflateTile(parent, inShelf = true))

        override fun onBindViewHolder(holder: TileHolder, position: Int) = holder.bind(entries[position])
    }

    // ---------- Cartão de app ----------

    /** Cartão com as medidas do tamanho escolhido (nas fileiras, um pouco maior). */
    private fun inflateTile(parent: ViewGroup, inShelf: Boolean): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_tile, parent, false)
        val density = parent.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        view.findViewById<View>(R.id.card).layoutParams.height = px(if (inShelf) tileSize.shelfArtDp else tileSize.artDp)
        if (inShelf) view.layoutParams.width = px(tileSize.shelfWidthDp)
        view.findViewById<TextView>(R.id.label).textSize = tileSize.textSp
        return view
    }

    inner class TileHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: FocusCard = view.findViewById(R.id.card)
        private val image: ImageView = view.findViewById(R.id.image)
        private val label: TextView = view.findViewById(R.id.label)
        private val density = view.resources.displayMetrics.density

        init {
            card.setOnClickListener { (card.tag as? AppEntry)?.let(onOpen) }
            card.setOnLongClickListener {
                (card.tag as? AppEntry)?.let(onOptions)
                true
            }
            // O nome acende junto com o cartão
            card.onFocusLook = { focused ->
                label.setTextColor(if (focused) LIGHT_INK else SOFT_INK)
                label.typeface = if (focused) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }

        fun bind(entry: AppEntry) {
            card.tag = entry
            card.contentDescription = entry.label
            label.text = entry.label
            val drawable = entry.image
            image.setImageDrawable(drawable)
            // Banners (TV) ocupam o cartão todo; ícones quadrados ficam centralizados
            val isBanner = drawable != null && drawable.intrinsicHeight > 0 &&
                drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight >= 1.4f
            if (isBanner) {
                image.scaleType = ImageView.ScaleType.CENTER_CROP
                image.setPadding(0, 0, 0, 0)
            } else {
                val pad = (card.layoutParams.height * 0.2f).toInt().coerceAtLeast((8 * density).toInt())
                image.scaleType = ImageView.ScaleType.FIT_CENTER
                image.setPadding(pad, pad, pad, pad)
            }
            card.invalidate()
        }
    }

    companion object {
        const val TYPE_TOP = 0
        const val TYPE_HERO = 1
        const val TYPE_SHORTCUTS = 2
        const val TYPE_SHELF = 3
        const val TYPE_HEADER = 4
        const val TYPE_TILE = 5

        private const val LIGHT_INK = 0xFFF6F8FB.toInt()
        private const val SOFT_INK = 0xC8FFFFFF.toInt()
        private const val DARK_INK = 0xFF2A0A15.toInt()

        /** Cores de cada atalho (degradê diagonal). */
        private val SHORTCUT_COLORS = mapOf(
            AppRepository.KEY_SETTINGS to intArrayOf(0xFF33438A.toInt(), 0xFF131A42.toInt()),
            AppRepository.KEY_WIFI to intArrayOf(0xFF0F8B95.toInt(), 0xFF0A2E4A.toInt()),
            AppRepository.KEY_BLUETOOTH to intArrayOf(0xFF2F6BF0.toInt(), 0xFF0B1D5A.toInt()),
            AppRepository.KEY_INPUTS to intArrayOf(0xFF8445F0.toInt(), 0xFF2A0F5A.toInt()),
            AppRepository.KEY_PICTURE to intArrayOf(0xFFF5813A.toInt(), 0xFF7A1D3A.toInt()),
            AppRepository.KEY_CUSTOMIZE to intArrayOf(0xFFB3243F.toInt(), 0xFF3A0A18.toInt()),
        )
        private val DEFAULT_SHORTCUT_COLORS = intArrayOf(0xFF33438A.toInt(), 0xFF131A42.toInt())
    }
}
