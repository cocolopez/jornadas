package com.perez.jornadas

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Genera un .xlsx (Excel) sin librerías externas: un zip con XML.
 *
 * Formato (igual al de la planilla de referencia): una hoja por mes y persona, con
 * DÍA | PRECIO | una columna por tipo de viático (Colectivo, Uber, Remis...) | TOTAL | NOTA,
 * fila TOTAL con las sumas, fila "Viáticos" con la suma de los viáticos y, en la última hoja,
 * "Total temporada" con la suma de todos los meses. Las hojas Personas / Especiales / Conceptos
 * van ocultas y sirven para volver a importar el archivo.
 */
object XlsxExporter {
    private val WD = listOf("L", "Ma", "Mi", "J", "V", "S", "D")
    private val MES = listOf(
        "ENERO", "FEBRERO", "MARZO", "ABRIL", "MAYO", "JUNIO",
        "JULIO", "AGOSTO", "SEPTIEMBRE", "OCTUBRE", "NOVIEMBRE", "DICIEMBRE"
    )

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun col(i: Int) = ('A' + i).toString()
    private fun ref(c: Int, r: Int) = "${col(c)}$r"
    private fun num(v: Double) = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun t(c: Int, r: Int, s: String, st: Int = 0) =
        """<c r="${ref(c, r)}" t="inlineStr" s="$st"><is><t xml:space="preserve">${esc(s)}</t></is></c>"""
    private fun n(c: Int, r: Int, v: Double, st: Int = 0) =
        """<c r="${ref(c, r)}" s="$st"><v>${num(v)}</v></c>"""
    private fun f(c: Int, r: Int, formula: String, cached: Double, st: Int = 0) =
        """<c r="${ref(c, r)}" s="$st"><f>${esc(formula)}</f><v>${num(cached)}</v></c>"""
    private fun row(r: Int, vararg cells: String) = """<row r="$r">${cells.joinToString("")}</row>"""
    private fun headers(r: Int, vararg h: String) = row(r, *h.mapIndexed { i, s -> t(i, r, s, 1) }.toTypedArray())

    private fun sheet(widths: List<Int>, rows: List<String>, freeze: Boolean, merges: List<String> = emptyList()): String {
        val view = if (freeze)
            """<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/><selection pane="bottomLeft"/></sheetView></sheetViews>"""
        else """<sheetViews><sheetView workbookViewId="0"/></sheetViews>"""
        val cols = widths.mapIndexed { i, w -> """<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""" }.joinToString("")
        val mergeTags = merges.joinToString("") { m -> "<mergeCell ref=\"$m\"/>" }
        val mg = if (merges.isEmpty()) "" else "<mergeCells count=\"${merges.size}\">$mergeTags</mergeCells>"
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">$view<cols>$cols</cols><sheetData>${rows.joinToString("")}</sheetData>$mg</worksheet>"""
    }

    private val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="2"><numFmt numFmtId="164" formatCode="&quot;$&quot;\ #,##0.00"/><numFmt numFmtId="165" formatCode="dd/mm/yyyy"/></numFmts><fonts count="4"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font><font><b/><sz val="14"/><name val="Calibri"/></font></fonts><fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF0F766E"/><bgColor indexed="64"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFD3F1EA"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="13"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="2" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="164" fontId="1" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1"/><xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyAlignment="1"><alignment horizontal="left"/></xf><xf numFmtId="0" fontId="1" fillId="3" borderId="0" xfId="0" applyFont="1" applyFill="1"/><xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="1" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="1" fontId="1" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="164" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="0" fontId="1" fillId="3" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center"/></xf></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""

    /** Nombre de hoja válido para Excel (sin []:*?/\ y hasta 31 letras). */
    fun sanitizeName(raw: String): String = raw.filter { it !in "[]:*?/\\" }.trim().take(31).ifBlank { "Persona" }

    private fun fmtMin(m: Int) = "${m / 60}:${(m % 60).toString().padStart(2, '0')}"

    private fun shiftText(s: Shift, placeName: (Long?) -> String?): String {
        val time = if (s.startMin != null && s.endMin != null) "${fmtMin(s.startMin)}-${fmtMin(s.endMin)}" else ""
        val place = placeName(s.placeId) ?: ""
        return listOf(time, place).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "Turno" }
    }

    private class Made(
        val name: String, val tr: Int, val totalCol: Int, val gt: Double,
        val rows: MutableList<String>, val widths: List<Int>, val merges: List<String>
    )

    fun build(
        persons: List<Person>, works: List<Workday>, expenses: List<Expense>,
        concepts: List<ExpenseConcept>, specials: List<SpecialDay>,
        shifts: List<Shift>, places: List<Place>, personPlaces: List<PersonPlace>, multi: Boolean
    ): ByteArray {
        val placeNames = places.associate { it.id to it.name }
        val placeName: (Long?) -> String? = { id -> id?.let { placeNames[it] } }
        val used = mutableSetOf("Personas", "Especiales", "Conceptos", "Lugares", "TarifasLugar", "Turnos")
        fun unique(base: String): String {
            var nm = base
            var k = 2
            while (nm in used) { nm = base.take(28) + " $k"; k++ }
            used += nm
            return nm
        }
        val sheets = mutableListOf<Triple<String, String, Boolean>>()   // nombre, xml, oculta

        // ---- Una hoja por mes y persona ----
        for (p in persons) {
            val groups = works.filter { it.personId == p.id }.groupBy {
                val d = LocalDate.ofEpochDay(it.date)
                d.year * 100 + d.monthValue
            }.toSortedMap()
            val made = mutableListOf<Made>()
            for ((ym, ws0) in groups) {
                val y = ym / 100
                val m = ym % 100
                val ws = ws0.sortedBy { it.date }
                val dates = ws.map { it.date }.toSet()
                val ex = expenses.filter { it.personId == p.id && it.date in dates }
                val cons = ex.map { it.concept }.distinct().sortedBy { it.lowercase() }
                val nC = cons.size
                val totalCol = 3 + nC
                val noteCol = totalCol + 1
                val pl = noteCol + 4

                val rows = mutableListOf<String>()
                rows += row(
                    1, t(0, 1, "DÍA", 1), t(1, 1, "", 1), t(2, 1, "PRECIO", 1),
                    *cons.mapIndexed { j, c -> t(3 + j, 1, c.uppercase(), 1) }.toTypedArray(),
                    t(totalCol, 1, "TOTAL", 1), t(noteCol, 1, "NOTA", 1), t(noteCol + 1, 1, "HORAS", 1), t(noteCol + 2, 1, "TURNOS", 1),
                    t(pl, 1, "PERSONA", 9), t(pl + 1, 1, p.name)
                )
                val colSum = DoubleArray(nC + 1)
                var gt = 0.0
                var totalHours = 0.0
                ws.forEachIndexed { i, w ->
                    val r = i + 2
                    val d = LocalDate.ofEpochDay(w.date)
                    val amts = cons.map { c -> ex.filter { it.date == w.date && it.concept == c }.sumOf { it.amount } }
                    val cells = mutableListOf(
                        t(0, r, WD[d.dayOfWeek.value - 1], 7),
                        n(1, r, (w.date + 25569).toDouble(), 4),
                        n(2, r, w.pay, 2)
                    )
                    amts.forEachIndexed { j, a -> if (a != 0.0) cells += n(3 + j, r, a, 2) }
                    cells += f(totalCol, r, "SUM(C$r:${col(2 + nC)}$r)", w.pay + amts.sum(), 2)
                    if (w.note.isNotBlank()) cells += t(noteCol, r, w.note)
                    val dayShifts = shifts.filter { it.personId == p.id && it.date == w.date }.sortedBy { it.startMin ?: Int.MAX_VALUE }
                    val hrs = dayShifts.sumOf { shiftHours(it.startMin, it.endMin) }
                    if (hrs > 0.0) { cells += n(noteCol + 1, r, hrs, 11); totalHours += hrs }
                    if (dayShifts.isNotEmpty()) cells += t(noteCol + 2, r, dayShifts.joinToString("; ") { shiftText(it, placeName) })
                    rows += row(r, *cells.toTypedArray())
                    colSum[0] += w.pay
                    amts.forEachIndexed { j, a -> colSum[1 + j] += a }
                    gt += w.pay + amts.sum()
                }
                val tr = ws.size + 2
                val tcells = mutableListOf(t(0, tr, "TOTAL", 5), t(1, tr, "", 5))
                for (k in 0..nC) tcells += f(2 + k, tr, "SUM(${col(2 + k)}2:${col(2 + k)}${tr - 1})", colSum[k], 3)
                tcells += f(totalCol, tr, "SUM(${col(totalCol)}2:${col(totalCol)}${tr - 1})", gt, 3)
                if (totalHours > 0.0) {
                    tcells += f(noteCol + 1, tr, "SUM(${col(noteCol + 1)}2:${col(noteCol + 1)}${tr - 1})", totalHours, 12)
                }
                rows += row(tr, *tcells.toTypedArray())
                if (nC > 0) {
                    rows += row(
                        tr + 1, t(1 + nC, tr + 1, "Viáticos", 9),
                        f(2 + nC, tr + 1, "SUM(D$tr:${col(2 + nC)}$tr)", colSum.drop(1).sum(), 10)
                    )
                }
                val base = if (multi) "${p.name.uppercase()} ${MES[m - 1]} $y" else "${MES[m - 1]} $y"
                made += Made(
                    unique(sanitizeName(base)), tr, totalCol, gt, rows,
                    listOf(5, 13, 16) + List(nC) { 16 } + listOf(18, 24, 9, 42, 3, 10, 18),
                    listOf("A1:B1", "A$tr:B$tr")
                )
            }
            // Total temporada: suma de todos los meses, en la última hoja
            if (made.size > 1) {
                val last = made.last()
                val sr = last.tr + 3
                val parts = listOf("${col(last.totalCol)}${last.tr}") +
                    made.dropLast(1).reversed().map { "'${it.name.replace("'", "''")}'!${col(it.totalCol)}${it.tr}" }
                last.rows += row(
                    sr, t(last.totalCol - 1, sr, "Total temporada", 9),
                    f(last.totalCol, sr, parts.joinToString("+"), made.sumOf { it.gt }, 10)
                )
            }
            for (mm in made) sheets += Triple(mm.name, sheet(mm.widths, mm.rows, true, mm.merges), false)
        }
        if (sheets.isEmpty()) {
            sheets += Triple("Sin datos", sheet(listOf(40), listOf(row(1, t(0, 1, "No hay días cargados en este período"))), false), false)
        }

        // ---- Hojas ocultas con la configuración (para volver a importar) ----
        val rp = mutableListOf(headers(1, "Nombre", "Pago base", "Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom"))
        persons.forEachIndexed { k, p ->
            val rw = k + 2
            val cells = mutableListOf(t(0, rw, p.name), n(1, rw, p.dailyPay, 2))
            p.weekdayRates().forEachIndexed { j, v -> if (v != null) cells += n(2 + j, rw, v, 2) }
            rp += row(rw, *cells.toTypedArray())
        }
        sheets += Triple("Personas", sheet(listOf(22, 14, 12, 12, 12, 12, 12, 12, 12), rp, true), true)

        val re = mutableListOf(headers(1, "Etiqueta", "Mes", "Día", "Año (0 = todos los años)", "Multiplicador"))
        specials.forEachIndexed { k, s ->
            val rw = k + 2
            re += row(rw, t(0, rw, s.label), n(1, rw, s.month.toDouble(), 7), n(2, rw, s.day.toDouble(), 7), n(3, rw, s.year.toDouble(), 7), n(4, rw, s.multiplier, 0))
        }
        sheets += Triple("Especiales", sheet(listOf(22, 8, 8, 24, 14), re, true), true)

        val rc = mutableListOf(headers(1, "Concepto", "Monto habitual"))
        concepts.forEachIndexed { k, c ->
            val rw = k + 2
            rc += row(rw, t(0, rw, c.name), n(1, rw, c.defaultAmount, 2))
        }
        sheets += Triple("Conceptos", sheet(listOf(24, 16), rc, true), true)

        val personName = persons.associate { it.id to it.name }
        val rl = mutableListOf(headers(1, "Lugar"))
        places.forEachIndexed { k, pl -> val rw = k + 2; rl += row(rw, t(0, rw, pl.name)) }
        sheets += Triple("Lugares", sheet(listOf(28), rl, true), true)

        val rt = mutableListOf(headers(1, "Persona", "Lugar", "Modo", "Monto"))
        personPlaces.forEachIndexed { k, pp ->
            val rw = k + 2
            rt += row(
                rw, t(0, rw, personName[pp.personId] ?: "?"), t(1, rw, placeNames[pp.placeId] ?: "?"),
                t(2, rw, if (pp.mode == "day") "por día" else "por hora"), n(3, rw, pp.rate, 2)
            )
        }
        sheets += Triple("TarifasLugar", sheet(listOf(22, 28, 14, 16), rt, true), true)

        val rsh = mutableListOf(headers(1, "Persona", "Fecha", "Lugar", "Desde (min)", "Hasta (min)", "Pago"))
        shifts.sortedWith(compareBy({ it.personId }, { it.date }, { it.startMin ?: 0 })).forEachIndexed { k, sft ->
            val rw = k + 2
            val cells = mutableListOf(t(0, rw, personName[sft.personId] ?: "?"), n(1, rw, (sft.date + 25569).toDouble(), 4))
            placeName(sft.placeId)?.let { cells += t(2, rw, it) }
            sft.startMin?.let { cells += n(3, rw, it.toDouble(), 7) }
            sft.endMin?.let { cells += n(4, rw, it.toDouble(), 7) }
            cells += n(5, rw, sft.pay, 2)
            rsh += row(rw, *cells.toTypedArray())
        }
        sheets += Triple("Turnos", sheet(listOf(22, 13, 28, 12, 12, 14), rsh, true), true)

        // ---- Empaquetar ----
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun add(name: String, content: String) {
                z.putNextEntry(ZipEntry(name)); z.write(content.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            val overrides = sheets.indices.joinToString("") {
                """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            add("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>$overrides</Types>""")
            add("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            val sheetTags = sheets.mapIndexed { i, s ->
                val hidden = if (s.third) " state=\"hidden\"" else ""
                """<sheet name="${esc(s.first)}" sheetId="${i + 1}"$hidden r:id="rId${i + 1}"/>"""
            }.joinToString("")
            add("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>$sheetTags</sheets></workbook>""")
            val rels = sheets.indices.joinToString("") {
                """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>"""
            }
            add("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            add("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, s -> add("xl/worksheets/sheet${i + 1}.xml", s.second) }
        }
        return bos.toByteArray()
    }
}
