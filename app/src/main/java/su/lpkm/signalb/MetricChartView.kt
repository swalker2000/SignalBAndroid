package su.lpkm.signalb

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import java.util.Locale
import kotlin.math.max

class MetricChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5CE1E6.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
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
    private val currentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val labelFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val labelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 10f * density
        isFakeBoldText = true
    }

    private var points: List<Pair<Long, Double>> = emptyList()
    private var showCurrentLine = false
    private var stale = false
    private var palette = DashPalette.BLUE
    private var windowStart = 0L
    private var windowEnd = 0L
    private var currentValue: Double? = null
    private var drawnY = Float.NaN
    private var animator: ValueAnimator? = null

    fun setPoints(values: List<Pair<Long, Double>>) {
        points = values
        if (!showCurrentLine) {
            currentValue = values.lastOrNull()?.second
            invalidate()
            return
        }
        if (currentValue == null) currentValue = values.lastOrNull()?.second
        animateCurrentLine()
    }

    fun setShowCurrentLine(enabled: Boolean) {
        showCurrentLine = enabled
        invalidate()
    }

    fun setPalette(next: DashPalette) {
        palette = next
        line.color = next.chartLine
        fill.color = next.chartFill
        grid.color = next.grid
        invalidate()
    }

    fun setWindow(startMs: Long, endMs: Long) {
        windowStart = startMs
        windowEnd = endMs
        invalidate()
    }

    fun setStale(value: Boolean) {
        if (stale == value) return
        stale = value
        invalidate()
    }

    fun setCurrentValue(value: Double?) {
        currentValue = value
        if (showCurrentLine) animateCurrentLine()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showCurrentLine) {
            drawClassic(canvas)
            return
        }
        drawDashboard(canvas)
    }

    private fun drawClassic(canvas: Canvas) {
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

    private fun drawDashboard(canvas: Canvas) {
        val labelWidth = 52f * density
        val left = paddingLeft.toFloat()
        val top = paddingTop.toFloat()
        val right = (width - paddingRight).toFloat() - labelWidth
        val bottom = (height - paddingBottom).toFloat()
        if (right <= left || bottom <= top) return

        val ink = if (stale) palette.muted else palette.chartLine
        val mark = if (stale) palette.muted else palette.currentLine
        line.color = ink
        fill.color = if (stale) (palette.muted and 0x00FFFFFF) or 0x33000000 else palette.chartFill
        currentPaint.color = mark
        marker.color = ink
        labelFill.color = palette.surface
        labelStroke.color = mark
        labelText.color = if (stale) palette.muted else palette.ink

        canvas.drawLine(left, bottom, right, bottom, grid)
        canvas.drawLine(left, (top + bottom) / 2f, right, (top + bottom) / 2f, grid)
        canvas.drawLine(left, top, right, top, grid)

        val loHi = scale()
        val lo = loHi.first
        val hi = loHi.second
        val minT = if (windowEnd > windowStart) windowStart else points.firstOrNull()?.first ?: 0L
        val maxT = if (windowEnd > windowStart) windowEnd else (points.lastOrNull()?.first ?: (minT + 1)).coerceAtLeast(minT + 1)

        if (points.size >= 2) {
            val path = Path()
            val area = Path()
            points.forEachIndexed { index, (time, value) ->
                val x = xOf(time, minT, maxT, left, right)
                val y = yOf(value, lo, hi, top, bottom)
                if (index == 0) {
                    path.moveTo(x, y)
                    area.moveTo(x, bottom)
                    area.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    area.lineTo(x, y)
                }
            }
            val last = points.last()
            val lastX = xOf(last.first, minT, maxT, left, right)
            val lastY = yOf(last.second, lo, hi, top, bottom)
            if (lastX < right) path.lineTo(right, lastY)
            area.lineTo(max(lastX, right), bottom)
            area.close()
            canvas.drawPath(area, fill)
            canvas.drawPath(path, line)
        }

        val current = currentValue ?: return
        val y = if (drawnY.isNaN()) yOf(current, lo, hi, top, bottom) else drawnY
        canvas.drawLine(left, y, right, y, currentPaint)
        canvas.drawCircle(right, y, 3.7f * density, marker)

        val text = formatCurrent(current)
        val padX = 5f * density
        val padY = 3f * density
        val textWidth = labelText.measureText(text)
        val box = RectF(
            right + 4f * density,
            y - labelText.textSize / 2f - padY,
            right + 4f * density + textWidth + padX * 2f,
            y + labelText.textSize / 2f + padY,
        )
        if (box.bottom > height) box.offset(0f, height - box.bottom)
        if (box.top < 0f) box.offset(0f, -box.top)
        canvas.drawRoundRect(box, 2f * density, 2f * density, labelFill)
        canvas.drawRoundRect(box, 2f * density, 2f * density, labelStroke)
        canvas.drawText(text, box.centerX(), box.centerY() + labelText.textSize / 3f, labelText)
    }

    private fun animateCurrentLine() {
        val current = currentValue
        if (current == null || width == 0 || height == 0) {
            drawnY = Float.NaN
            invalidate()
            return
        }
        val top = paddingTop.toFloat()
        val bottom = (height - paddingBottom).toFloat()
        val (lo, hi) = scale()
        val target = yOf(current, lo, hi, top, bottom)
        if (drawnY.isNaN()) {
            drawnY = target
            invalidate()
            return
        }
        animator?.cancel()
        animator = ValueAnimator.ofFloat(drawnY, target).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                drawnY = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun scale(): Pair<Double, Double> {
        val values = points.map { it.second } + listOfNotNull(currentValue)
        if (values.isEmpty()) return 0.0 to 1.0
        val minV = values.min()
        val maxV = values.max()
        val span = (maxV - minV).takeIf { it > 0.0001 } ?: 1.0
        return minV to (minV + span)
    }

    private fun xOf(time: Long, minT: Long, maxT: Long, left: Float, right: Float): Float {
        val span = (maxT - minT).coerceAtLeast(1L).toFloat()
        return left + (right - left) * ((time - minT).toFloat() / span)
    }

    private fun yOf(value: Double, lo: Double, hi: Double, top: Float, bottom: Float): Float {
        val span = (hi - lo).takeIf { it > 0.0001 } ?: 1.0
        return top + (bottom - top) * (1f - ((value - lo) / span).toFloat())
    }

    private fun formatCurrent(value: Double): String {
        val digits = if (kotlin.math.abs(value) >= 100) 0 else 1
        return String.format(Locale.US, "%.${digits}f", value)
    }
}
