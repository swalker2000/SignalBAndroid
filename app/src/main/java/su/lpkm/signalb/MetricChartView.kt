package su.lpkm.signalb

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

class MetricChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5CE1E6.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * resources.displayMetrics.density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x335CE1E6
        style = Paint.Style.FILL
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x3376A9DA
        strokeWidth = 1f
    }
    private var points: List<Pair<Long, Double>> = emptyList()

    fun setPoints(values: List<Pair<Long, Double>>) {
        points = values
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = paddingLeft.toFloat()
        val top = paddingTop.toFloat()
        val right = (width - paddingRight).toFloat()
        val bottom = (height - paddingBottom).toFloat()
        if (right <= left || bottom <= top) return
        canvas.drawLine(left, bottom, right, bottom, grid)
        canvas.drawLine(left, (top + bottom) / 2f, right, (top + bottom) / 2f, grid)
        if (points.size < 2) return
        val minT = points.first().first
        val maxT = points.last().first.coerceAtLeast(minT + 1)
        val minV = points.minOf { it.second }
        val maxV = points.maxOf { it.second }
        val span = (maxV - minV).takeIf { it > 0.0001 } ?: 1.0
        val path = Path()
        val area = Path()
        points.forEachIndexed { index, (time, value) ->
            val x = left + (right - left) * ((time - minT).toFloat() / (maxT - minT).toFloat())
            val y = bottom - (bottom - top) * ((value - minV) / span).toFloat()
            if (index == 0) {
                path.moveTo(x, y)
                area.moveTo(x, bottom)
                area.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(right, bottom)
        area.close()
        canvas.drawPath(area, fill)
        canvas.drawPath(path, line)
    }
}
