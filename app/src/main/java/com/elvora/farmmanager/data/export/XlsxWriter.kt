package com.elvora.farmmanager.data.export

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExcelSheetData(
    val name: String,
    val headers: List<String>,
    val rows: List<List<Any?>>,
)

/**
 * Pure Kotlin OOXML (.xlsx) workbook writer using java.util.zip.ZipOutputStream.
 * Zero heavy dependencies (no Apache POI AWT/javax issues on Android).
 * Produces valid .xlsx files compatible with Microsoft Excel, Google Sheets, and LibreOffice Calc.
 */
object XlsxWriter {

    fun writeWorkbook(sheets: List<ExcelSheetData>, output: OutputStream) {
        val safeSheets = sheets.ifEmpty {
            listOf(ExcelSheetData("Sheet1", listOf("Info"), listOf(listOf("No data"))))
        }.mapIndexed { idx, sheet ->
            sheet.copy(name = sanitizeSheetName(sheet.name, idx + 1))
        }

        ZipOutputStream(output).use { zip ->
            writeEntry(zip, "[Content_Types].xml", contentTypesXml(safeSheets.size))
            writeEntry(zip, "_rels/.rels", rootRelsXml())
            writeEntry(zip, "xl/workbook.xml", workbookXml(safeSheets))
            writeEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(safeSheets.size))
            writeEntry(zip, "xl/styles.xml", stylesXml())
            safeSheets.forEachIndexed { idx, sheet ->
                writeEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheetXml(sheet))
            }
        }
    }

    private fun writeEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun sanitizeSheetName(raw: String, fallbackIdx: Int): String {
        val cleaned = raw.replace(Regex("""[\\/*?:\[\]]"""), " ").trim().take(31)
        return cleaned.ifBlank { "Sheet$fallbackIdx" }
    }

    private fun escapeXml(value: String): String = buildString(value.length + 8) {
        for (c in value) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c.code >= 0x20 || c == '\t' || c == '\n') append(c)
            }
        }
    }

    private fun columnRef(colIndex: Int): String {
        var idx = colIndex
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.append(('A' + (idx % 26)))
            idx = (idx / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun workbookXml(sheets: List<ExcelSheetData>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheets.forEachIndexed { idx, s ->
            append("""<sheet name="${escapeXml(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun stylesXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<fonts count="2">""" +
            """<font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="3">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1F6E43"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="2">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>""" +
            """</cellXfs>""" +
            """</styleSheet>"""

    private fun sheetXml(sheet: ExcelSheetData): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        append("<sheetData>")

        // Header row (styled forest green + white bold)
        append("""<row r="1">""")
        sheet.headers.forEachIndexed { cIdx, h ->
            val ref = "${columnRef(cIdx)}1"
            append("""<c r="$ref" s="1" t="inlineStr"><is><t>${escapeXml(h)}</t></is></c>""")
        }
        append("</row>")

        // Data rows
        sheet.rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 2
            append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${columnRef(cIdx)}$rowNum"
                when (cell) {
                    null -> Unit
                    is Number -> {
                        val numStr = cell.toString()
                        if (numStr != "NaN" && numStr != "Infinity" && numStr != "-Infinity") {
                            append("""<c r="$ref"><v>$numStr</v></c>""")
                        } else {
                            append("""<c r="$ref" t="inlineStr"><is><t>${escapeXml(numStr)}</t></is></c>""")
                        }
                    }
                    else -> {
                        append("""<c r="$ref" t="inlineStr"><is><t>${escapeXml(cell.toString())}</t></is></c>""")
                    }
                }
            }
            append("</row>")
        }

        append("</sheetData></worksheet>")
    }
}
