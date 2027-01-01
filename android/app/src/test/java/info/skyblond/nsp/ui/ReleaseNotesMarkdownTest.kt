package info.skyblond.nsp.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesMarkdownTest {

    @Test
    fun parse_handlesHeadingsListsAndParagraphs() {
        val notes = """
            ## Added

            - Live location map
            - Camera nicknames

            1. First step
            2. Second step

            Plain paragraph
            on two lines.
        """.trimIndent()

        assertEquals(
            listOf(
                ReleaseNoteBlock.Heading(2, "Added"),
                ReleaseNoteBlock.BulletList(
                    listOf(
                        ReleaseNoteItem("Live location map"),
                        ReleaseNoteItem("Camera nicknames")
                    )
                ),
                ReleaseNoteBlock.OrderedList(
                    listOf(
                        ReleaseNoteItem("First step"),
                        ReleaseNoteItem("Second step")
                    )
                ),
                ReleaseNoteBlock.Paragraph("Plain paragraph\non two lines.")
            ),
            parseReleaseNotes(notes)
        )
    }

    @Test
    fun parse_tracksListIndentationDepth() {
        val notes = "- Parent\n  - Child\n    - Grandchild"
        assertEquals(
            listOf(
                ReleaseNoteBlock.BulletList(
                    listOf(
                        ReleaseNoteItem("Parent", depth = 0),
                        ReleaseNoteItem("Child", depth = 1),
                        ReleaseNoteItem("Grandchild", depth = 2)
                    )
                )
            ),
            parseReleaseNotes(notes)
        )
    }

    @Test
    fun parse_acceptsCrlfAndSkipsReferenceDefinitionsAndRules() {
        val notes = "# Title\r\n\r\n---\r\n\r\n[1.2.0]: https://example.com/compare\r\n\r\n- One"
        assertEquals(
            listOf(
                ReleaseNoteBlock.Heading(1, "Title"),
                ReleaseNoteBlock.BulletList(listOf(ReleaseNoteItem("One")))
            ),
            parseReleaseNotes(notes)
        )
    }

    @Test
    fun parse_keepsUnknownSyntaxAsText() {
        assertEquals(
            listOf(ReleaseNoteBlock.Paragraph("> not a quote")),
            parseReleaseNotes("> not a quote")
        )
        assertEquals(
            listOf(ReleaseNoteBlock.Paragraph("**unclosed")),
            parseReleaseNotes("**unclosed")
        )
    }

    @Test
    fun inline_parsesEmphasisCodeAndLinks() {
        assertEquals(
            listOf(
                ReleaseNoteInline.Text("Use "),
                ReleaseNoteInline.Bold(listOf(ReleaseNoteInline.Text("GPS"))),
                ReleaseNoteInline.Text(" and "),
                ReleaseNoteInline.Italic(listOf(ReleaseNoteInline.Text("only"))),
                ReleaseNoteInline.Text(" "),
                ReleaseNoteInline.Code("sha256"),
                ReleaseNoteInline.Text(" "),
                ReleaseNoteInline.Link(
                    listOf(ReleaseNoteInline.Bold(listOf(ReleaseNoteInline.Text("docs")))),
                    "https://example.com/a"
                )
            ),
            parseReleaseNoteInline("Use **GPS** and *only* `sha256` [**docs**](https://example.com/a)")
        )
    }

    @Test
    fun inline_handlesBoldItalicStrikethroughAndEscapes() {
        assertEquals(
            listOf(
                ReleaseNoteInline.Bold(
                    listOf(ReleaseNoteInline.Italic(listOf(ReleaseNoteInline.Text("both"))))
                ),
                ReleaseNoteInline.Text(" "),
                ReleaseNoteInline.Strikethrough(listOf(ReleaseNoteInline.Text("old"))),
                ReleaseNoteInline.Text(" *literal*")
            ),
            parseReleaseNoteInline("***both*** ~~old~~ \\*literal\\*")
        )
    }

    @Test
    fun inline_keepsUnderscoresInsideWordsLiteral() {
        assertEquals(
            listOf(ReleaseNoteInline.Text("snake_case_name")),
            parseReleaseNoteInline("snake_case_name")
        )
        assertEquals(
            listOf(
                ReleaseNoteInline.Text("a "),
                ReleaseNoteInline.Italic(listOf(ReleaseNoteInline.Text("word"))),
                ReleaseNoteInline.Text(" b")
            ),
            parseReleaseNoteInline("a _word_ b")
        )
    }

    @Test
    fun plainText_stripsMarkdownMarkers() {
        val notes = "## 更新\n\n- 修复 **相机唤醒** 问题\n- 详见 [发布页](https://example.com)"
        assertEquals("更新\n修复 相机唤醒 问题\n详见 发布页", releaseNotesPlainText(notes))
    }

    @Test
    fun parse_skipsBilingualWrapperHeadings() {
        val notes = "更新内容:\n\n- 中文条目\n\nUpdates:\n\n- English item"
        assertEquals(
            listOf(
                ReleaseNoteBlock.BulletList(listOf(ReleaseNoteItem("中文条目"))),
                ReleaseNoteBlock.BulletList(listOf(ReleaseNoteItem("English item")))
            ),
            parseReleaseNotes(notes)
        )
    }

    @Test
    fun split_separatesBilingualBlocks() {
        val notes = """
            ### 新增

            - 首页新增实时位置地图
            - 地图隐私遮罩

            ### Added

            - Live location map on Home
            - Map privacy mask
        """.trimIndent()
        val split = splitReleaseNotesByLanguage(parseReleaseNotes(notes))
        assertEquals(
            listOf(
                ReleaseNoteBlock.Heading(3, "新增"),
                ReleaseNoteBlock.BulletList(
                    listOf(ReleaseNoteItem("首页新增实时位置地图"), ReleaseNoteItem("地图隐私遮罩"))
                )
            ),
            split[ReleaseNoteLanguage.Chinese]
        )
        assertEquals(
            listOf(
                ReleaseNoteBlock.Heading(3, "Added"),
                ReleaseNoteBlock.BulletList(
                    listOf(ReleaseNoteItem("Live location map on Home"), ReleaseNoteItem("Map privacy mask"))
                )
            ),
            split[ReleaseNoteLanguage.English]
        )
    }

    @Test
    fun plainText_prefersRequestedLanguageAndFallsBack() {
        val notes = "- 中文条目\n- 另一条\n\n- English item"
        assertEquals("中文条目\n另一条", releaseNotesPlainText(notes, ReleaseNoteLanguage.Chinese))
        assertEquals("English item", releaseNotesPlainText(notes, ReleaseNoteLanguage.English))
        assertEquals("English only", releaseNotesPlainText("- English only", ReleaseNoteLanguage.Chinese))
    }
}
