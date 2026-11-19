package com.paperchat.data.attachments.office

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.fail
import org.junit.Test

/** FR-R10-07 验收：路径安全、单条目 / 总解压上限、XXE、外部关系。 */
class OfficeZipSecurityTest {

    @Test
    fun rejectsDotDotAbsoluteAndBackslashEntryNames() {
        assertThat(OfficeZip.isSafeEntryName("xl/worksheets/sheet1.xml")).isTrue()
        assertThat(OfficeZip.isSafeEntryName("../evil.xml")).isFalse()
        assertThat(OfficeZip.isSafeEntryName("xl/../../evil.xml")).isFalse()
        assertThat(OfficeZip.isSafeEntryName("/etc/passwd")).isFalse()
        assertThat(OfficeZip.isSafeEntryName("C:/Windows/system32/x.xml")).isFalse()
        assertThat(OfficeZip.isSafeEntryName("xl\\worksheets\\sheet1.xml")).isFalse()
        assertThat(OfficeZip.isSafeEntryName("./xl/workbook.xml")).isFalse()
        assertThat(OfficeZip.isSafeEntryName("")).isFalse()
    }

    @Test
    fun externalRelationshipTargetsAreNotFollowed() {
        assertThat(OfficeTargets.resolve("xl", "http://evil.example/sheet.xml")).isNull()
        assertThat(OfficeTargets.resolve("xl", "https://evil.example/sheet.xml")).isNull()
        assertThat(OfficeTargets.resolve("xl", "../../secret.xml")).isNull()
        assertThat(OfficeTargets.resolve("xl", "..\\secret.xml")).isNull()
        assertThat(OfficeTargets.resolve("xl", "worksheets/sheet1.xml"))
            .isEqualTo("xl/worksheets/sheet1.xml")
        assertThat(OfficeTargets.resolve("xl", "/xl/worksheets/sheet1.xml"))
            .isEqualTo("xl/worksheets/sheet1.xml")
    }

    @Test
    fun entryOverSingleLimitFailsWithTooLarge() {
        val file = OfficeFixtures.zip(
            "big-entry.xlsx",
            mapOf("xl/worksheets/sheet1.xml" to "a".repeat(4096)),
        )

        try {
            OfficeZip.open(file).use { zip ->
                OfficeZip.openText(
                    zip = zip,
                    entryName = "xl/worksheets/sheet1.xml",
                    maxBytes = 16,
                    budget = DecompressBudget(),
                )!!.use { it.readText() }
            }
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.TOO_LARGE)
        }
    }

    @Test
    fun totalDecompressBudgetFailsWithTooLarge() {
        val file = OfficeFixtures.zip(
            "budget.xlsx",
            mapOf("xl/worksheets/sheet1.xml" to "b".repeat(4096)),
        )

        try {
            OfficeZip.open(file).use { zip ->
                OfficeZip.openText(
                    zip = zip,
                    entryName = "xl/worksheets/sheet1.xml",
                    maxBytes = 1024 * 1024,
                    budget = DecompressBudget(limit = 32),
                )!!.use { it.readText() }
            }
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.TOO_LARGE)
        }
    }

    @Test
    fun whitelistedEntryWithUnsafeNameIsRejected() {
        val file = OfficeFixtures.zip(
            "unsafe.zip",
            mapOf("../evil.xml" to "<x/>"),
        )

        try {
            OfficeZip.open(file).use { zip ->
                OfficeZip.openText(
                    zip = zip,
                    entryName = "../evil.xml",
                    maxBytes = 1024,
                    budget = DecompressBudget(),
                )!!.use { it.readText() }
            }
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.UNREADABLE)
        }
    }

    @Test
    fun externalEntityInSharedStringsIsNotResolved() {
        val xxe = """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<!DOCTYPE sst [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>""" +
            """<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            "<si><t>前置</t></si><si><t>&xxe;</t></si><si><t>正常</t></si></sst>"
        val sheet =
            """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<!DOCTYPE worksheet SYSTEM "http://evil.example/worksheet.dtd">""" +
                """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
                "<sheetData>" +
                """<row r="1"><c r="A1" t="s"><v>0</v></c>""" +
                """<c r="B1" t="s"><v>1</v></c>""" +
                """<c r="C1" t="s"><v>2</v></c></row>""" +
                "</sheetData></worksheet>"
        val file = OfficeFixtures.zip(
            "xxe.xlsx",
            linkedMapOf(
                "xl/workbook.xml" to OfficeFixtures.workbook(
                    OfficeFixtures.sheetTag("表", "rId1", sheetId = 1),
                ),
                "xl/_rels/workbook.xml.rels" to OfficeFixtures.relationships(
                    "rId1" to "worksheets/sheet1.xml",
                ),
                "xl/sharedStrings.xml" to xxe,
                "xl/worksheets/sheet1.xml" to sheet,
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("正常")
        assertThat(document.text).doesNotContain("root:")
        assertThat(document.text).doesNotContain("/bin/")
    }

    @Test
    fun doctypeInSlideXmlIsIgnored() {
        val slide =
            """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<!DOCTYPE sld [<!ENTITY secret SYSTEM "file:///etc/hostname">]>""" +
                """<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
                "<p:cSld><p:spTree><p:sp><p:txBody>" +
                """<a:p><a:r><a:t>标题</a:t></a:r></a:p>""" +
                """<a:p><a:r><a:t>&secret;</a:t></a:r></a:p>""" +
                "</p:txBody></p:sp></p:spTree></p:cSld></p:sld>"
        val file = OfficeFixtures.zip(
            "doctype.pptx",
            mapOf("ppt/slides/slide1.xml" to slide),
        )

        val document = PptxParser.parse(file)

        assertThat(document.text).contains("标题")
        // 实体没有被展开：留在原文里，也不会读到本机文件。
        assertThat(document.text).contains("&secret;")
    }
}
