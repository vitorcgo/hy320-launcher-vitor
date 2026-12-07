package dev.hy320.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import dev.hy320.launcher.R
import kotlin.math.min

/**
 * Cartão focável: cantos arredondados, fundo sólido ou em degradê e, com o
 * foco, cresce um pouco, ganha borda na cor de destaque e uma sombra colorida.
 *
 * É a peça de todos os itens da tela (apps, atalhos, botões, linhas de menu).
 * Desenha só formas simples, sem desfoque: leve para a GPU do projetor.
 */
open class FocusCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private val density = resources.displayMetrics.density
    private val radius: Float
    private val pill: Boolean

    /** Quanto cresce com o foco (1 = não cresce). */
    var focusScale: Float

    /** Borda de destaque no foco (linhas de menu usam só o fundo claro). */
    var focusBorder: Boolean

    /** Fundo normal; null = a cor de cartão do tema atual. */
    var fill: Int? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Sem fundo nenhum (só aparece com o foco, se houver [focusedFill]). */
    var transparent = false

    /** Fundo com foco; null = o mesmo de [fill]. */
    var focusedFill: Int? = null

    /** Degradê diagonal no lugar de [fill] (atalhos do topo). */
    var gradient: IntArray? = null
        set(value) {
            field = value
            gradientShader = null
            invalidate()
        }

    /** Fio de luz no alto do cartão. */
    var shine = true

    /** Avisado quando o foco muda, para o conteúdo trocar de cor. */
    var onFocusLook: ((Boolean) -> Unit)? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var gradientShader: Shader? = null
    private var shaderWidth = 0
    private var shaderHeight = 0
    private var shineShader: Shader? = null
    private var shineRadius = -1f

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.FocusCard)
        radius = a.getDimension(R.styleable.FocusCard_cardRadius, 10 * density)
        pill = a.getBoolean(R.styleable.FocusCard_cardPill, false)
        focusScale = a.getFloat(R.styleable.FocusCard_focusScale, 1.08f)
        focusBorder = a.getBoolean(R.styleable.FocusCard_focusBorder, true)
        a.recycle()
        isFocusable = true
        isClickable = true
        // O destaque de foco é desenhado aqui; sem isto o Android põe um
        // retângulo cinza próprio por cima do cartão focado
        defaultFocusHighlightEnabled = false
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius())
            }
        }
        clipToOutline = true
    }

    private fun cornerRadius() = if (pill) min(width, height) / 2f else radius

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        val level = Style.animations
        val scale = when {
            !gainFocus || level == 0 -> 1f
            level == 1 -> 1f + (focusScale - 1f) * 0.6f
            else -> focusScale
        }
        outlineSpotShadowColor = Style.accentColor
        outlineAmbientShadowColor = Style.accentColor
        val lift = if (gainFocus && focusBorder) 10 * density else 0f
        if (level == 0) {
            scaleX = scale
            scaleY = scale
            translationZ = lift
        } else {
            animate().scaleX(scale).scaleY(scale).translationZ(lift)
                .setDuration(if (level == 2) 200L else 120L)
                .setInterpolator(if (gainFocus && level == 2) OvershootInterpolator(1.2f) else DecelerateInterpolator())
                .start()
        }
        onFocusLook?.invoke(gainFocus)
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = cornerRadius()
        rect.set(0f, 0f, w, h)

        val colors = gradient
        if (colors != null) {
            if (gradientShader == null || shaderWidth != width || shaderHeight != height) {
                gradientShader = LinearGradient(0f, 0f, w, h, colors, null, Shader.TileMode.CLAMP)
                shaderWidth = width
                shaderHeight = height
            }
            fillPaint.shader = gradientShader
            canvas.drawRoundRect(rect, r, r, fillPaint)
            fillPaint.shader = null
        } else {
            val color = (if (isFocused) focusedFill else null) ?: if (transparent) null else fill ?: Style.surface
            if (color != null) {
                fillPaint.color = color
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }

        super.dispatchDraw(canvas)

        if (shine && h > 0) {
            // Recria o degradê só se o raio mudar (nada de objetos novos a cada quadro)
            if (shineShader == null || shineRadius != r) {
                shineShader = LinearGradient(0f, 0f, 0f, r.coerceAtLeast(1f),
                    0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
                shineRadius = r
            }
            shinePaint.strokeWidth = density
            shinePaint.shader = shineShader
            val inset = density / 2f
            rect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(rect, r, r, shinePaint)
        }
        if (isFocused && focusBorder) {
            val stroke = 3 * density
            borderPaint.strokeWidth = stroke
            borderPaint.color = Style.accentColor
            rect.set(stroke / 2f, stroke / 2f, w - stroke / 2f, h - stroke / 2f)
            canvas.drawRoundRect(rect, r - stroke / 2f, r - stroke / 2f, borderPaint)
        }
    }
}
