package dev.tmuxremote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextGeometricTransform
import kotlin.math.abs

/** tmux places borders and block glyphs in single cells; Android's fallback font may not. */
internal class TerminalCellMetrics(private val measurer: TextMeasurer, private val style: TextStyle) {
    val cellWidth = advance('M').coerceAtLeast(1f)
    private val scales = mutableMapOf<Char, Float>()

    fun alignDecorations(line: AnnotatedString): AnnotatedString {
        var result: AnnotatedString.Builder? = null
        var index = 0
        while (index < line.length) {
            val symbol = line[index++]
            if (symbol !in '\u2500'..'\u259f') continue // Box Drawing and Block Elements.
            val start = index - 1
            while (index < line.length && line[index] == symbol) index++
            val scale = scales.getOrPut(symbol) { scaleToCell(symbol) }
            if (scale != 1f) {
                val builder = result ?: AnnotatedString.Builder(line).also { result = it }
                builder.addStyle(SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = scale)), start, index)
            }
        }
        return result?.toAnnotatedString() ?: line
    }

    private fun scaleToCell(symbol: Char): Float {
        val natural = advance(symbol)
        var bestDifference = abs(natural - cellWidth)
        if (natural <= 0f || bestDifference < 0.01f) return 1f
        var best = 1f
        var low = if (natural < cellWidth) 1f else 0.25f
        var high = if (natural > cellWidth) 1f else 4f
        var scale = (cellWidth / natural).coerceIn(low, high)
        // Android can snap advances to whole pixels at small sizes. Verify the actual
        // shaped width rather than assuming a scale of 5/6 turns a 6 px glyph into 5 px.
        repeat(10) {
            val width = advance(symbol, scale)
            val difference = abs(width - cellWidth)
            if (difference < 0.01f) return scale
            if (difference < bestDifference) {
                best = scale
                bestDifference = difference
            }
            if (width > cellWidth) high = scale else low = scale
            scale = (low + high) / 2f
        }
        return best
    }

    private fun advance(symbol: Char, scale: Float = 1f): Float {
        // Measure a run so rounding one glyph does not introduce drift along long borders.
        val sample = symbol.toString().repeat(32)
        val text = if (scale == 1f) AnnotatedString(sample) else AnnotatedString(sample,
            listOf(AnnotatedString.Range(SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = scale)), 0, sample.length)))
        val layout = measurer.measure(text, style, softWrap = false, maxLines = 1)
        return (layout.getLineRight(0) - layout.getLineLeft(0)) / 32f
    }
}

@Composable
internal fun rememberTerminalCellMetrics(style: TextStyle): TerminalCellMetrics {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    return remember(measurer, style) { TerminalCellMetrics(measurer, style) }
}
