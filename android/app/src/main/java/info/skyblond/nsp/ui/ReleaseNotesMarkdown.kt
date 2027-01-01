package info.skyblond.nsp.ui

/**
 * Lightweight Markdown model for release notes shown in the About page.
 *
 * Covers only what the release notes pipeline actually writes (see `doc/release.md`):
 * headings, paragraphs, bullet and numbered lists, and inline bold / italic / strikethrough /
 * code / links. Parsing is pure Kotlin so it can be unit-tested without Android.
 */
sealed interface ReleaseNoteBlock {
    data class Heading(val level: Int, val text: String) : ReleaseNoteBlock
    data class Paragraph(val text: String) : ReleaseNoteBlock
    data class BulletList(val items: List<ReleaseNoteItem>) : ReleaseNoteBlock
    data class OrderedList(val items: List<ReleaseNoteItem>) : ReleaseNoteBlock
}

/** One list entry; [depth] is the nesting level derived from the leading indentation. */
data class ReleaseNoteItem(val text: String, val depth: Int = 0)

/** Inline span inside a block's text. */
sealed interface ReleaseNoteInline {
    data class Text(val text: String) : ReleaseNoteInline
    data class Bold(val children: List<ReleaseNoteInline>) : ReleaseNoteInline
    data class Italic(val children: List<ReleaseNoteInline>) : ReleaseNoteInline
    data class Strikethrough(val children: List<ReleaseNoteInline>) : ReleaseNoteInline
    data class Code(val text: String) : ReleaseNoteInline
    data class Link(val children: List<ReleaseNoteInline>, val url: String) : ReleaseNoteInline
}

private val HEADING = Regex("""^\s{0,3}(#{1,6})\s+(.*?)\s*#*\s*$""")
private val BULLET = Regex("""^([ \t]*)([-*+])\s+(.*)$""")
private val ORDERED = Regex("""^([ \t]*)(\d{1,3})[.)]\s+(.*)$""")
private val LINK_REFERENCE = Regex("""^\s{0,3}\[[^\]]+]:\s*\S+.*$""")
private val THEMATIC_BREAK = Regex("""^\s{0,3}([-*_])(?:\s*\1){2,}\s*$""")
private val WRAPPER_LINE = Regex("""^(更新内容|Updates|Release notes)\s*[:：]?$""", RegexOption.IGNORE_CASE)

/** Language of a block, detected from Han characters so bilingual notes can be split apart. */
enum class ReleaseNoteLanguage { Chinese, English }

/** Splits release notes into block-level elements. Unknown syntax degrades to plain paragraphs. */
fun parseReleaseNotes(markdown: String): List<ReleaseNoteBlock> {
    val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<ReleaseNoteBlock>()
    val paragraphLines = mutableListOf<String>()
    val bulletItems = mutableListOf<ReleaseNoteItem>()
    val orderedItems = mutableListOf<ReleaseNoteItem>()

    fun flushParagraph() {
        if (paragraphLines.isNotEmpty()) {
            val text = paragraphLines.joinToString("\n").trim()
            paragraphLines.clear()
            // Bilingual release notes wrap their sections with "更新内容:" / "Updates:";
            // the manifest generator strips them, but tolerate raw notes too.
            if (text.isNotEmpty() && !WRAPPER_LINE.matches(text)) {
                blocks += ReleaseNoteBlock.Paragraph(text)
            }
        }
    }

    fun flushBullets() {
        if (bulletItems.isNotEmpty()) {
            blocks += ReleaseNoteBlock.BulletList(bulletItems.toList())
            bulletItems.clear()
        }
    }

    fun flushOrdered() {
        if (orderedItems.isNotEmpty()) {
            blocks += ReleaseNoteBlock.OrderedList(orderedItems.toList())
            orderedItems.clear()
        }
    }

    fun flushLists() {
        flushBullets()
        flushOrdered()
    }

    for (rawLine in lines) {
        val line = rawLine.trimEnd()
        if (line.isBlank()) {
            flushParagraph()
            flushLists()
            continue
        }
        // Reference definitions and horizontal rules carry no user-visible text here.
        if (LINK_REFERENCE.matches(line) || THEMATIC_BREAK.matches(line)) continue

        val heading = HEADING.matchEntire(line)
        if (heading != null) {
            flushParagraph()
            flushLists()
            val text = heading.groupValues[2].trim()
            if (text.isNotEmpty()) {
                blocks += ReleaseNoteBlock.Heading(heading.groupValues[1].length, text)
            }
            continue
        }

        val bullet = BULLET.matchEntire(line)
        if (bullet != null) {
            flushParagraph()
            flushOrdered()
            bulletItems += ReleaseNoteItem(
                text = bullet.groupValues[3].trim(),
                depth = listDepth(bullet.groupValues[1])
            )
            continue
        }

        val ordered = ORDERED.matchEntire(line)
        if (ordered != null) {
            flushParagraph()
            flushBullets()
            orderedItems += ReleaseNoteItem(
                text = ordered.groupValues[3].trim(),
                depth = listDepth(ordered.groupValues[1])
            )
            continue
        }

        flushLists()
        paragraphLines += line.trim()
    }
    flushParagraph()
    flushLists()
    return blocks
}

private fun listDepth(indent: String): Int {
    val width = indent.sumOf { if (it == '\t') 4 else 1 }
    return (width / 2).coerceAtMost(3)
}

/** Parses inline emphasis, code spans and links inside one block's text. */
fun parseReleaseNoteInline(text: String): List<ReleaseNoteInline> = parseInline(text)

private fun parseInline(text: String): List<ReleaseNoteInline> {
    val nodes = mutableListOf<ReleaseNoteInline>()
    val literal = StringBuilder()
    fun flushLiteral() {
        if (literal.isNotEmpty()) {
            nodes += ReleaseNoteInline.Text(literal.toString())
            literal.clear()
        }
    }

    var i = 0
    val length = text.length
    while (i < length) {
        val c = text[i]
        when {
            c == '\\' && i + 1 < length -> {
                literal.append(text[i + 1])
                i += 2
            }

            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushLiteral()
                    nodes += ReleaseNoteInline.Code(text.substring(i + 1, end).trim())
                    i = end + 1
                } else {
                    literal.append(c)
                    i++
                }
            }

            c == '[' -> {
                val link = parseLink(text, i)
                if (link != null) {
                    flushLiteral()
                    nodes += link.first
                    i = link.second
                } else {
                    literal.append(c)
                    i++
                }
            }

            c == '*' && text.startsWith("***", i) -> {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    flushLiteral()
                    nodes += ReleaseNoteInline.Bold(
                        listOf(ReleaseNoteInline.Italic(parseInline(text.substring(i + 3, end))))
                    )
                    i = end + 3
                } else {
                    literal.append(c)
                    i++
                }
            }

            c == '*' && text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flushLiteral()
                    nodes += ReleaseNoteInline.Bold(parseInline(text.substring(i + 2, end)))
                    i = end + 2
                } else {
                    literal.append(c)
                    i++
                }
            }

            c == '~' && text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flushLiteral()
                    nodes += ReleaseNoteInline.Strikethrough(parseInline(text.substring(i + 2, end)))
                    i = end + 2
                } else {
                    literal.append(c)
                    i++
                }
            }

            c == '*' -> {
                val end = findClosingSingle(text, i + 1, '*')
                if (end > i + 1) {
                    flushLiteral()
                    nodes += ReleaseNoteInline.Italic(parseInline(text.substring(i + 1, end)))
                    i = end + 1
                } else {
                    literal.append(c)
                    i++
                }
            }

            c == '_' && (i == 0 || !text[i - 1].isLetterOrDigit()) -> {
                val end = findClosingUnderscore(text, i + 1)
                if (end > i + 1) {
                    flushLiteral()
                    nodes += ReleaseNoteInline.Italic(parseInline(text.substring(i + 1, end)))
                    i = end + 1
                } else {
                    literal.append(c)
                    i++
                }
            }

            else -> {
                literal.append(c)
                i++
            }
        }
    }
    flushLiteral()
    return nodes
}

/** Finds a single-character closing marker that is not part of a doubled marker. */
private fun findClosingSingle(text: String, from: Int, marker: Char): Int {
    var j = from
    while (j < text.length) {
        if (text[j] == marker && j > from) {
            val prevIsMarker = text[j - 1] == marker
            val nextIsMarker = j + 1 < text.length && text[j + 1] == marker
            if (!prevIsMarker && !nextIsMarker) return j
        }
        j++
    }
    return -1
}

/** Underscore emphasis does not apply inside words (`snake_case` stays literal). */
private fun findClosingUnderscore(text: String, from: Int): Int {
    var j = from
    while (j < text.length) {
        if (text[j] == '_' && j > from) {
            val nextIsWord = j + 1 < text.length && text[j + 1].isLetterOrDigit()
            val prevIsMarker = text[j - 1] == '_'
            if (!nextIsWord && !prevIsMarker) return j
        }
        j++
    }
    return -1
}

private fun parseLink(text: String, start: Int): Pair<ReleaseNoteInline, Int>? {
    val labelEnd = text.indexOf(']', start + 1)
    if (labelEnd <= start + 1) return null
    if (labelEnd + 1 >= text.length || text[labelEnd + 1] != '(') return null
    val urlEnd = text.indexOf(')', labelEnd + 2)
    if (urlEnd <= labelEnd + 2) return null
    val url = text.substring(labelEnd + 2, urlEnd).trim().removeSurrounding("<", ">")
    if (url.isEmpty()) return null
    val label = text.substring(start + 1, labelEnd)
    return ReleaseNoteInline.Link(parseInline(label), url) to (urlEnd + 1)
}

private fun containsHan(text: String): Boolean = text.any { c ->
    val code = c.code
    code in 0x3400..0x4DBF || code in 0x4E00..0x9FFF || code in 0xF900..0xFAFF
}

private fun inlinePlainText(nodes: List<ReleaseNoteInline>): String = nodes.joinToString("") { node ->
    when (node) {
        is ReleaseNoteInline.Text -> node.text
        is ReleaseNoteInline.Bold -> inlinePlainText(node.children)
        is ReleaseNoteInline.Italic -> inlinePlainText(node.children)
        is ReleaseNoteInline.Strikethrough -> inlinePlainText(node.children)
        is ReleaseNoteInline.Code -> node.text
        is ReleaseNoteInline.Link -> inlinePlainText(node.children)
    }
}

private fun blockPlainText(block: ReleaseNoteBlock): String = when (block) {
    is ReleaseNoteBlock.Heading -> inlinePlainText(parseReleaseNoteInline(block.text))
    is ReleaseNoteBlock.Paragraph -> inlinePlainText(parseReleaseNoteInline(block.text))
    is ReleaseNoteBlock.BulletList -> block.items.joinToString("\n") {
        inlinePlainText(parseReleaseNoteInline(it.text))
    }
    is ReleaseNoteBlock.OrderedList -> block.items.joinToString("\n") {
        inlinePlainText(parseReleaseNoteInline(it.text))
    }
}

/** Language of a block: Chinese when it contains any Han character, English otherwise. */
fun ReleaseNoteBlock.language(): ReleaseNoteLanguage =
    if (containsHan(blockPlainText(this))) ReleaseNoteLanguage.Chinese else ReleaseNoteLanguage.English

/**
 * Splits bilingual notes into their Chinese and English blocks while keeping each language's
 * internal order. Absent languages are omitted from the map.
 */
fun splitReleaseNotesByLanguage(
    blocks: List<ReleaseNoteBlock>
): Map<ReleaseNoteLanguage, List<ReleaseNoteBlock>> {
    val chinese = mutableListOf<ReleaseNoteBlock>()
    val english = mutableListOf<ReleaseNoteBlock>()
    blocks.forEach { block ->
        when (block.language()) {
            ReleaseNoteLanguage.Chinese -> chinese += block
            ReleaseNoteLanguage.English -> english += block
        }
    }
    return buildMap {
        if (chinese.isNotEmpty()) put(ReleaseNoteLanguage.Chinese, chinese)
        if (english.isNotEmpty()) put(ReleaseNoteLanguage.English, english)
    }
}

/**
 * Strips Markdown to a plain-text string, used for the collapsed preview on About. When
 * [language] is given and the notes contain that language, only its blocks are returned.
 */
fun releaseNotesPlainText(markdown: String, language: ReleaseNoteLanguage? = null): String {
    val blocks = parseReleaseNotes(markdown)
    val selected = language?.let { splitReleaseNotesByLanguage(blocks)[it] } ?: blocks
    val effective = selected.ifEmpty { blocks }
    return effective.joinToString("\n") { blockPlainText(it) }.trim()
}
