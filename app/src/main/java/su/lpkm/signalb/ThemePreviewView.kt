package su.lpkm.signalb

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

class ThemePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private var palette = DashPalette.BLUE
    private var selected = false
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1f }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
        strokeJoin = Paint.Join.ROUND
    }
    private val current = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 10f * density
    }

    fun bind(next: DashPalette, isSelected: Boolean) {
        palette = next
        selected = isSelected
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        fill.color = palette.bg
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        grid.color = palette.grid
        val step = 10f * density
        var x = 0f
        while (x <= width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), grid)
            x += step
        }
        var y = 0f
        while (y <= height) {
            canvas.drawLine(0f, y, width.toFloat(), y, grid)
            y += step
        }
        val left = 8f * density
        val right = width - 8f * density
        val top = 8f * density
        val bottom = height - 18f * density
        val path = Path()
        val samples = floatArrayOf(0.55f, 0.42f, 0.62f, 0.35f, 0.48f, 0.28f, 0.4f)
        samples.forEachIndexed { index, value ->
            val px = left + (right - left) * index / (samples.size - 1)
            val py = top + (bottom - top) * value
            if (index == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        line.color = palette.chartLine
        canvas.drawPath(path, line)
        val currentY = top + (bottom - top) * 0.4f
        current.color = palette.currentLine
        canvas.drawLine(left, currentY, right, currentY, current)
        caption.color = palette.ink
        canvas.drawText(palette.title, width / 2f, height - 5f * density, caption)
        border.color = if (selected) palette.accent else palette.line
        canvas.drawRect(1f, 1f, width - 1f, height - 1f, border)
    }
}
