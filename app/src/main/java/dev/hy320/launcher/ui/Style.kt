package dev.hy320.launcher.ui

import android.graphics.Color

data class Accent(val id: String, val name: String, val color: Int)

/**
 * Estado visual compartilhado por toda a tela: cor de destaque, nível das
 * animações e as cores do tema atual. Nada aqui desfoca ou recalcula imagens:
 * a interface usa só cores sólidas e degradês, que a GPU fraca do projetor
 * desenha sem esforço.
 */
object Style {

    val accents = listOf(
        Accent("vinho", "Vinho", 0xFFB3243F.toInt()),
        Accent("branco", "Branco", 0xFFFFFFFF.toInt()),
        Accent("gelo", "Azul gelo", 0xFF8FD3FF.toInt()),
        Accent("rosa", "Rosa", 0xFFFF8FC7.toInt()),
        Accent("ambar", "Âmbar", 0xFFFFCF7A.toInt()),
        Accent("menta", "Menta", 0xFF8EF0C6.toInt()),
        Accent("lavanda", "Lavanda", 0xFFB9A6FF.toInt()),
    )

    fun accent(id: String?) = accents.firstOrNull { it.id == id } ?: accents[0]

    /** Borda e brilho do item focado. */
    var accentColor = accents[0].color

    /** Vinho da marca: detalhes, botão principal e marcas das seções. */
    const val WINE = 0xFFB3243F.toInt()
    const val WINE_DARK = 0xFF5E0F25.toInt()

    /** 0 desligadas, 1 reduzidas, 2 completas. */
    var animations = 2

    /** Fundo dos cartões (um pouco mais claro que o fundo do tema). */
    var surface = 0xFF1C2140.toInt()

    /** Cor de base do tema, usada nos véus que deixam o texto legível. */
    var base = 0xFF0A0F24.toInt()

    fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** Mistura [a] com [b]; t = 0 dá [a], t = 1 dá [b]. */
    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt()
        return Color.argb(
            ch(Color.alpha(a), Color.alpha(b)), ch(Color.red(a), Color.red(b)),
            ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)),
        )
    }
}
