package dev.hy320.launcher

import android.content.Context
import dev.hy320.launcher.ui.Backdrop
import dev.hy320.launcher.ui.Style

/** Preferências do usuário, guardadas localmente no projetor. */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    /** Pacotes favoritos, na ordem escolhida. */
    var favorites: List<String>
        get() = sp.getString(KEY_FAVORITES, "")!!.split('\n').filter { it.isNotEmpty() }
        set(value) = sp.edit().putString(KEY_FAVORITES, value.joinToString("\n")).apply()

    /** Apps abertos pelo launcher, do mais recente para o mais antigo. */
    var recents: List<String>
        get() = sp.getString(KEY_RECENTS, "")!!.split('\n').filter { it.isNotEmpty() }
        set(value) = sp.edit().putString(KEY_RECENTS, value.joinToString("\n")).apply()

    fun recordLaunch(pkg: String) {
        recents = (listOf(pkg) + (recents - pkg)).take(MAX_RECENTS)
    }

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, emptySet())!!.toSet()
        set(value) = sp.edit().putStringSet(KEY_HIDDEN, value).apply()

    /**
     * Foto do fundo: a foto do casal que vem no app ([Backdrop.COUPLE_PHOTO]),
     * uma imagem do usuário ("file:...") ou vazio (só o tema).
     */
    var wallpaper: String
        get() {
            // Na primeira vez da versão 2.0, a foto do casal vira o fundo
            // (a não ser que já houvesse uma imagem própria escolhida)
            if (!sp.getBoolean("photoOffered", false)) {
                val current = sp.getString("wallpaper", "")!!
                sp.edit().putBoolean("photoOffered", true)
                    .putString("wallpaper", if (current.startsWith("file:")) current else Backdrop.COUPLE_PHOTO)
                    .apply()
            }
            return sp.getString("wallpaper", Backdrop.COUPLE_PHOTO)!!
        }
        set(value) = sp.edit().putString("wallpaper", value).apply()

    /** Tema de cores do fundo e dos cartões. */
    var theme: String
        get() = sp.getString("theme2", "vinho")!!
        set(value) = sp.edit().putString("theme2", value).apply()

    /** Força da foto no fundo: 0 discreta, 1 média, 2 forte. */
    var photoIntensity: Int
        get() = sp.getInt("photoIntensity", 1)
        set(value) = sp.edit().putInt("photoIntensity", value).apply()

    var animations: Int
        get() = sp.getInt("animations", 2)
        set(value) = sp.edit().putInt("animations", value).apply()

    var accent: String
        get() = sp.getString("accent2", Style.accents[0].id)!!
        set(value) = sp.edit().putString("accent2", value).apply()

    /** 0 grande, 1 médio, 2 pequeno, 3 mínimo. */
    var iconSize: Int
        get() = sp.getInt("iconSize", 1)
        set(value) = sp.edit().putInt("iconSize", value).apply()

    /** Fileiras da tela inicial (desligadas, somem da tela; os dados continuam guardados). */
    var showFavorites: Boolean
        get() = sp.getBoolean("showFavorites", false)
        set(value) = sp.edit().putBoolean("showFavorites", value).apply()

    var showRecents: Boolean
        get() = sp.getBoolean("showRecents", true)
        set(value) = sp.edit().putBoolean("showRecents", value).apply()

    /** Filtro do controle ligado (o FilterGuard mantém o sistema de acordo). */
    var filterEnabled: Boolean
        get() = sp.getBoolean("filterEnabled", true)
        set(value) = sp.edit().putBoolean("filterEnabled", value).apply()

    /** Copia os ajustes visuais para o estado global da tela. */
    fun applyToStyle() {
        Style.animations = animations
        Style.accentColor = Style.accent(accent).color
        Backdrop.applyTheme(theme)
    }

    fun toggleFavorite(pkg: String) {
        favorites = if (pkg in favorites) favorites - pkg else favorites + pkg
    }

    /** Move o favorito uma posição (delta -1 = esquerda, +1 = direita). */
    fun moveFavorite(pkg: String, delta: Int) {
        val list = favorites.toMutableList()
        val from = list.indexOf(pkg)
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.removeAt(from)
        list.add(to, pkg)
        favorites = list
    }

    fun hide(pkg: String) {
        hidden = hidden + pkg
        favorites = favorites - pkg
        recents = recents - pkg
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_RECENTS = "recents"
        const val KEY_HIDDEN = "hidden"
        const val MAX_RECENTS = 8
    }
}
