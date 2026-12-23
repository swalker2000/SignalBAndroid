package su.lpkm.signalb

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.FrameLayout

class CadPanelLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xC2071C34.toInt()
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x57A5D4FF
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0xADD4ECFF.toInt()
    }

    init {
        setWillNotDraw(false)
        val pad = (12 * density).toInt()
        if (paddingLeft == 0 && paddingTop == 0) setPadding(pad, pad, pad, pad)
    }

    fun applyPalette(palette: DashPalette) {
        fill.color = palette.surface
        stroke.color = palette.line
        tick.color = palette.inkSecondary
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = 0.5f * density
        canvas.drawRect(inset, inset, width - inset, height - inset, fill)
        canvas.drawRect(inset, inset, width - inset, height - inset, stroke)
        val arm = 9f * density
        val x0 = 1f * density
        val y0 = 1f * density
        val x1 = width - 1f * density
        val y1 = height - 1f * density
        canvas.drawLine(x0, y0, x0 + arm, y0, tick)
        canvas.drawLine(x0, y0, x0, y0 + arm, tick)
        canvas.drawLine(x1, y0, x1 - arm, y0, tick)
        canvas.drawLine(x1, y0, x1, y0 + arm, tick)
        canvas.drawLine(x0, y1, x0 + arm, y1, tick)
        canvas.drawLine(x0, y1, x0, y1 - arm, tick)
        canvas.drawLine(x1, y1, x1 - arm, y1, tick)
        canvas.drawLine(x1, y1, x1, y1 - arm, tick)
        super.onDraw(canvas)
    }
}
