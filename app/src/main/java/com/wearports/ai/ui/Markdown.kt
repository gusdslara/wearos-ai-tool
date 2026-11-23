package com.wearports.ai.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * Small markdown subset tuned for a watch: headings, bold, italic, inline code, bullets,
 * numbered lists, links (shown as text) and [n] citation markers (dimmed). Tables collapse to lines.
 */
fun markdown(src: String, accent: Color, muted: Color): AnnotatedString = buildAnnotatedString {
    var first = true
    for (raw in src.replace("\r", "").lines()) {
        var line = raw.trimEnd()
        if (line.matches(Regex("""^\s*\|?\s*:?-{2,}.*$"""))) continue // table separator / hr
        if (!first) append('\n')
        first = false
        val heading = Regex("""^#{1,6}\s+(.*)$""").find(line)
        if (heading != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = accent, fontSize = 15.sp)) {
                inline(heading.groupValues[1], accent, muted)
            }
            continue
        }
        if (line.trimStart().startsWith("|")) line = line.trim().trim('|').split('|').joinToString(" · ") { it.trim() }
        val bullet = Regex("""^(\s*)[-*+]\s+(.*)$""").find(line)
        val numbered = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""").find(line)
        when {
            bullet != null -> {
                append("  ".repeat(bullet.groupValues[1].length / 2))
                withStyle(SpanStyle(color = accent)) { append("• ") }
                inline(bullet.groupValues[2], accent, muted)
            }
            numbered != null -> {
                withStyle(SpanStyle(color = accent)) { append(numbered.groupValues[2] + ". ") }
                inline(numbered.groupValues[3], accent, muted)
            }
            line.startsWith(">") -> withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = muted)) {
                inline(line.trimStart('>', ' '), accent, muted)
            }
            else -> inline(line, accent, muted)
        }
    }
}

private val token = Regex("""\*\*(.+?)\*\*|__(.+?)__|\*(.+?)\*|_(.+?)_|`([^`]+)`|\[([^\]]+)]\((https?://[^)]+)\)|\[(\d+)]""")

private fun AnnotatedString.Builder.inline(s: String, accent: Color, muted: Color) {
    var i = 0
    for (m in token.findAll(s)) {
        append(s.substring(i, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() || g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(g[1].ifEmpty { g[2] }) }
            g[3].isNotEmpty() || g[4].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[3].ifEmpty { g[4] }) }
            g[5].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = accent)) { append(g[5]) }
            g[6].isNotEmpty() -> withStyle(SpanStyle(color = accent)) { append(g[6]) }
            g[8].isNotEmpty() -> withStyle(SpanStyle(color = muted, fontSize = 10.sp)) { append("[${g[8]}]") }
        }
        i = m.range.last + 1
    }
    append(s.substring(i))
}
