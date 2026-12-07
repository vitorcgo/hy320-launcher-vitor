package dev.hy320.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Environment
import dev.hy320.launcher.R
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Fundo da tela inicial: um tema de cores desenhado pelo próprio launcher
 * (degradê, brilhos, estrelas e um arco de luz) e, por cima, opcionalmente uma
 * foto, misturada com suavidade para continuar discreta.
 *
 * Tudo é desenhado uma vez, numa imagem do tamanho da tela; depois a janela
 * só a exibe. Nenhum desfoque ou efeito roda a cada quadro.
 */
object Backdrop {

    data class Option(val id: String, val name: String)

    private class Glow(val x: Float, val y: Float, val radius: Float, val color: Int)

    private class Theme(
        val id: String,
        val name: String,
        val top: Int,
        val bottom: Int,
        val glows: List<Glow>,
        val stars: Int,
    )

    private val themes = listOf(
        Theme("vinho", "Vinho", 0xFF0A0407.toInt(), 0xFF2A0A15.toInt(), listOf(
            Glow(0.85f, 0.08f, 0.55f, 0x908E1B3A.toInt()),
            Glow(0.08f, 0.95f, 0.50f, 0x805E0F25.toInt()),
            Glow(0.55f, 1.10f, 0.45f, 0x50C2566E.toInt()),
        ), stars = 70),
        Theme("noite", "Noite estrelada", 0xFF040714.toInt(), 0xFF141A3D.toInt(), listOf(
            Glow(0.82f, 0.10f, 0.55f, 0x803B5BDB.toInt()),
            Glow(0.10f, 0.95f, 0.50f, 0x706C3BDB.toInt()),
            Glow(0.50f, 1.10f, 0.45f, 0x502F8FD8.toInt()),
        ), stars = 90),
        Theme("aurora", "Aurora", 0xFF070B1E.toInt(), 0xFF1A1240.toInt(), listOf(
            Glow(0.18f, 0.28f, 0.55f, 0x902EC4B6.toInt()),
            Glow(0.78f, 0.22f, 0.50f, 0x907B5CFF.toInt()),
            Glow(0.58f, 0.95f, 0.48f, 0x80FF6FB5.toInt()),
        ), stars = 50),
        Theme("oceano", "Oceano", 0xFF021626.toInt(), 0xFF0A3550.toInt(), listOf(
            Glow(0.25f, 0.80f, 0.55f, 0x8000B4D8.toInt()),
            Glow(0.80f, 0.30f, 0.50f, 0x803A86FF.toInt()),
        ), stars = 30),
        Theme("crepusculo", "Crepúsculo", 0xFF1A0718.toInt(), 0xFF3F1624.toInt(), listOf(
            Glow(0.20f, 0.90f, 0.55f, 0x90FF8C42.toInt()),
            Glow(0.75f, 0.70f, 0.45f, 0x80D7263D.toInt()),
            Glow(0.60f, 0.10f, 0.40f, 0x60FFD166.toInt()),
        ), stars = 40),
        Theme("floresta", "Floresta", 0xFF04100B.toInt(), 0xFF0E2A20.toInt(), listOf(
            Glow(0.30f, 0.30f, 0.50f, 0x802D936C.toInt()),
            Glow(0.80f, 0.85f, 0.50f, 0x70A7C957.toInt()),
        ), stars = 35),
        Theme("grafite", "Grafite", 0xFF0A0B0E.toInt(), 0xFF1A1D24.toInt(), listOf(
            Glow(0.25f, 0.30f, 0.50f, 0x603A3F4B.toInt()),
            Glow(0.80f, 0.75f, 0.50f, 0x604A6FA5.toInt()),
        ), stars = 0),
    )

    /** A foto que já vem no app. */
    const val COUPLE_PHOTO = "res:nos_dois"

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    /** Nome da pasta de imagens, no armazenamento interno e na raiz do pendrive. */
    const val FOLDER = "Wallpapers"

    /** Opacidade da foto em cada intensidade (Discreta, Média, Forte). */
    private val PHOTO_ALPHA = intArrayOf(150, 205, 255)

    fun publicFolder(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)

    fun imagesIn(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in imageExtensions }.orEmpty()

    fun themes(): List<Option> = themes.map { Option(it.id, it.name) }

    private fun theme(id: String) = themes.firstOrNull { it.id == id } ?: themes[0]

    /** Copia as cores do tema para o estado visual da tela. */
    fun applyTheme(id: String) {
        val t = theme(id)
        Style.base = t.top
        Style.surface = Style.mix(t.bottom, 0xFFFFFFFF.toInt(), 0.10f)
    }

    fun userImages(context: Context): List<Option> =
        listOfNotNull(context.getExternalFilesDir("wallpapers"), publicFolder())
            .flatMap(::imagesIn)
            .sortedBy { it.name.lowercase() }
            .map { Option("file:${it.absolutePath}", it.nameWithoutExtension) }

    /**
     * Desenha o fundo completo. null quando a imagem do usuário ainda não pode
     * ser lida: no boot o launcher abre antes de o armazenamento montar.
     */
    fun render(context: Context, themeId: String, photo: String, intensity: Int, w: Int, h: Int): Bitmap? {
        val image = when {
            photo.isEmpty() -> null
            photo == COUPLE_PHOTO -> decodeResource(context, R.drawable.fundo_nos_dois, h)
            photo.startsWith("file:") -> decodeFile(File(photo.removePrefix("file:")), h) ?: return null
            else -> null
        }
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawTheme(canvas, theme(themeId), w, h)
        if (image != null) {
            drawPhoto(canvas, image, PHOTO_ALPHA[intensity.coerceIn(0, 2)], w, h)
            image.recycle()
        }
        drawVignette(canvas, w, h)
        return bitmap
    }

    private fun drawTheme(canvas: Canvas, t: Theme, w: Int, h: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), t.top, t.bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val size = max(w, h)
        for (g in t.glows) {
            val cx = g.x * w
            val cy = g.y * h
            val r = g.radius * size
            paint.shader = RadialGradient(cx, cy, r, g.color, g.color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, paint)
        }
        paint.shader = null

        // Estrelas: sempre nas mesmas posições (semente fixa), mais na metade de cima
        val random = Random(t.id.hashCode())
        repeat(t.stars) {
            val x = random.nextFloat() * w
            val y = random.nextFloat().let { it * it } * h * 0.8f
            val bright = random.nextFloat()
            paint.color = Style.withAlpha(0xFFFFFFFF.toInt(), (40 + bright * 150).toInt())
            canvas.drawCircle(x, y, (0.6f + bright * 1.4f) * h / 720f, paint)
        }

        // Arco de luz atravessando a tela, com um halo largo e fraco
        val oval = RectF(-0.25f * w, 0.16f * h, 1.25f * w, 1.9f * h)
        val arcShader = LinearGradient(0f, 0f, w.toFloat(), 0f,
            intArrayOf(0x00FFFFFF, 0x66FFFFFF, 0xAAFFFFFF.toInt(), 0x33FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.25f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
        paint.style = Paint.Style.STROKE
        paint.shader = arcShader
        paint.alpha = 40
        paint.strokeWidth = 22f * h / 720f
        canvas.drawArc(oval, 195f, 150f, false, paint)
        paint.alpha = 150
        paint.strokeWidth = 1.6f * h / 720f
        canvas.drawArc(oval, 195f, 150f, false, paint)
        paint.style = Paint.Style.FILL
        paint.shader = null
    }

    /**
     * Foto em pé (como a do casal): fica à direita, em altura total, e some aos
     * poucos para a esquerda e para baixo. Foto deitada: cobre a tela, mais
     * apagada à esquerda, onde ficam os textos.
     */
    private fun drawPhoto(canvas: Canvas, image: Bitmap, alpha: Int, w: Int, h: Int) {
        val portrait = image.height > image.width * 0.9f
        val area = if (portrait) RectF(w * 0.50f, 0f, w.toFloat(), h.toFloat()) else RectF(0f, 0f, w.toFloat(), h.toFloat())
        val scale = max(area.width() / image.width, area.height() / image.height)
        val srcW = area.width() / scale
        val srcH = area.height() / scale
        // Recorte um pouco abaixo do meio, onde costumam estar os rostos
        val left = ((image.width - srcW) / 2f).coerceAtLeast(0f)
        val top = ((image.height - srcH) * 0.55f).coerceAtLeast(0f)
        val src = Rect(left.toInt(), top.toInt(), (left + srcW).toInt(), (top + srcH).toInt())

        // A camada inteira entra com a opacidade escolhida (Discreta, Média, Forte)
        val layer = canvas.saveLayerAlpha(area, alpha)
        canvas.drawBitmap(image, src, area, Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))

        // Máscara: transparência suave nas bordas, sem emenda com o tema por baixo
        val mask = Paint(Paint.ANTI_ALIAS_FLAG)
        mask.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        val fadeEnd = area.left + area.width() * (if (portrait) 0.22f else 0.7f)
        val startAlpha = if (portrait) 0x00 else 0x40
        mask.shader = LinearGradient(area.left, 0f, fadeEnd, 0f,
            Style.withAlpha(0, startAlpha), 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(area, mask)
        // Some só perto da fileira de apps, sem apagar os rostos
        mask.shader = LinearGradient(0f, h * 0.80f, 0f, h.toFloat(),
            0xFF000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
        canvas.drawRect(area, mask)
        canvas.restoreToCount(layer)
    }

    /** Cantos um pouco mais escuros: dá profundidade e destaca o centro. */
    private fun drawVignette(canvas: Canvas, w: Int, h: Int) {
        val paint = Paint(Paint.DITHER_FLAG)
        val r = max(w, h) * 0.75f
        paint.shader = RadialGradient(w * 0.5f, h * 0.45f, r,
            intArrayOf(0x00000000, 0x00000000, 0x66000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun decodeResource(context: Context, id: Int, height: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, id, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds, height) }
        return BitmapFactory.decodeResource(context.resources, id, options)
    }

    private fun decodeFile(file: File, height: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds, height) }
        return BitmapFactory.decodeFile(file.path, options)
    }

    /** Reduz na leitura (potência de 2) sem ficar menor que o necessário. */
    private fun sampleFor(bounds: BitmapFactory.Options, height: Int): Int {
        var sample = 1
        val needed = height * 0.9f
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= needed &&
            bounds.outHeight / (sample * 2) >= needed) sample *= 2
        return sample
    }
}
