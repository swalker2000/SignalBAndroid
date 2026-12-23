package su.lpkm.signalb

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.FrameLayout

class BlueprintLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private val minor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1594CEFF
        strokeWidth = 1f
    }
    private val major = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x3394CEFF
        strokeWidth = 1.2f
    }

    init {
        setWillNotDraw(false)
        setBackgroundColor(0xFF0C3156.toInt())
    }

    fun applyPalette(palette: DashPalette) {
        setBackgroundColor(palette.bg)
        minor.color = (palette.grid and 0x00FFFFFF) or 0x15000000
        major.color = palette.grid
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val step = 20f * resources.displayMetrics.density
        var index = 0
        var x = 0f
        while (x <= width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), if (index % 5 == 0) major else minor)
            x += step
            index += 1
        }
        index = 0
        var y = 0f
        while (y <= height) {
            canvas.drawLine(0f, y, width.toFloat(), y, if (index % 5 == 0) major else minor)
            y += step
            index += 1
        }
    }
}
