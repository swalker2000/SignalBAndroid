package su.lpkm.signalb

object ObdFormula {
    fun evaluate(formula: String, bytes: IntArray): Double? {
        return try {
            Parser(formula, bytes).parse()
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val text: String, private val bytes: IntArray) {
        private var index = 0

        fun parse(): Double {
            val value = expression()
            skip()
            if (index != text.length) error("хвост формулы")
            return value
        }

        private fun expression(): Double {
            var value = term()
            while (true) {
                skip()
                value = when (peek()) {
                    '+' -> { index++; value + term() }
                    '-' -> { index++; value - term() }
                    else -> return value
                }
            }
        }

        private fun term(): Double {
            var value = factor()
            while (true) {
                skip()
                value = when (peek()) {
                    '*' -> { index++; value * factor() }
                    '/' -> { index++; value / factor() }
                    else -> return value
                }
            }
        }

        private fun factor(): Double {
            skip()
            return when (val ch = peek()) {
                '+' -> { index++; factor() }
                '-' -> { index++; -factor() }
                '(' -> {
                    index++
                    val value = expression()
                    skip()
                    if (peek() != ')') error("нет скобки")
                    index++
                    value
                }
                in 'A'..'Z' -> {
                    index++
                    val offset = ch - 'A'
                    if (offset >= bytes.size) error("нет байта")
                    bytes[offset].toDouble()
                }
                else -> number()
            }
        }

        private fun number(): Double {
            skip()
            val start = index
            while (index < text.length && (text[index].isDigit() || text[index] == '.')) index++
            if (start == index) error("ожидалось число")
            return text.substring(start, index).toDouble()
        }

        private fun skip() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        private fun peek(): Char = if (index < text.length) text[index] else '\u0000'
    }
}

data class ObdParam(
    val key: String,
    val command: String,
    val header: String,
    val formula: String,
    val minBytes: Int,
)
