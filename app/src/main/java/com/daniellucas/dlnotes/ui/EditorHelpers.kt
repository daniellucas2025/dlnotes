package com.daniellucas.dlnotes.ui

private val URL_IN_TEXT = Regex("""(?<![">=/])\b(https?://|www\.)[^\s<>"]+""", RegexOption.IGNORE_CASE)

fun autoLinkHtml(html: String): String {
    if (html.isBlank()) return html
    val parts = html.split(Regex("(?=<)|(?<=>)"))
    var insideAnchor = false
    return parts.joinToString("") { part ->
        val lower = part.lowercase()
        when {
            lower.startsWith("<a ") || lower == "<a>" -> { insideAnchor = true; part }
            lower.startsWith("</a") -> { insideAnchor = false; part }
            part.startsWith("<") || insideAnchor -> part
            else -> URL_IN_TEXT.replace(part) { m ->
                val raw = m.value.trimEnd('.', ',', ';', ')', ']')
                val trail = m.value.removePrefix(raw)
                val href = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
                """<a href="$href">$raw</a>$trail"""
            }
        }
    }
}

fun parseNamedBookmarks(raw: String): Map<Int, String> {
    if (raw.isBlank()) return emptyMap()
    val sep = if (raw.contains('|')) '|' else ','
    return raw.split(sep).mapNotNull { token ->
        val t = token.trim()
        if (t.isEmpty()) return@mapNotNull null
        val colon = t.indexOf(':')
        if (colon > 0) {
            val idx = t.substring(0, colon).trim().toIntOrNull() ?: return@mapNotNull null
            idx to t.substring(colon + 1).trim()
        } else {
            val idx = t.toIntOrNull() ?: return@mapNotNull null
            idx to ""
        }
    }.toMap()
}

fun serializeNamedBookmarks(map: Map<Int, String>): String =
    map.entries.sortedBy { it.key }.joinToString("|") { (idx, label) ->
        val clean = label.replace("|", " ").replace(":", "-").trim()
        if (clean.isEmpty()) idx.toString() else "$idx:$clean"
    }
