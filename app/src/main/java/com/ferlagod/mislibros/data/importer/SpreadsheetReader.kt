// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.importer

import com.ferlagod.mislibros.util.TooLargeException
import com.ferlagod.mislibros.util.readLimited
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.util.zip.ZipInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParser
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

/** Una hoja leída: filas con su número original (el que se ve en Excel) y sus celdas como texto. */
data class SheetTable(val name: String, val rows: List<SheetRow>)
data class SheetRow(val number: Int, val cells: List<String>)

/**
 * Lee .xlsx y .csv sin librerías externas.
 *
 * Un .xlsx es un ZIP con ficheros XML dentro. Apache POI lo hace todo, pero añadiría unos 10 MB a
 * la app para leer cuatro columnas, así que aquí se lee solo lo necesario.
 */
object SpreadsheetReader {

    private const val MAX_ENTRY = 60 * 1024 * 1024

    /** Tope de todo el .xlsx descomprimido: mil hojas de 50 MB pasarían el límite por fichero. */
    private const val MAX_TOTAL = 80 * 1024 * 1024
    /** Un Excel normal tiene unas decenas de ficheros dentro. */
    private const val MAX_ENTRIES = 5_000

    class UnsupportedFileException : IOException("Formato no reconocido")

    fun read(bytes: ByteArray): List<SheetTable> = when {
        // Los ZIP empiezan siempre por «PK».
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> readXlsx(bytes)
        // Firma del .xls antiguo: es otro formato completamente distinto.
        bytes.size > 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() -> throw UnsupportedFileException()
        else -> listOf(SheetTable("CSV", readCsv(decode(bytes))))
    }

    // ------------------------------------------------------------------
    // XLSX
    // ------------------------------------------------------------------

    internal fun readXlsx(bytes: ByteArray, maxTotal: Int = MAX_TOTAL): List<SheetTable> {
        val files = HashMap<String, ByteArray>()
        var left = maxTotal
        var entries = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw TooLargeException()
                val name = entry.name.removePrefix("/")
                if (name.endsWith(".xml") || name.endsWith(".rels")) {
                    files[name] = zip.readLimited(minOf(MAX_ENTRY, left)).also { left -= it.size }
                }
            }
        }
        val workbook = files["xl/workbook.xml"] ?: throw UnsupportedFileException()

        // El libro dice cómo se llama cada hoja; el fichero .rels dice en qué XML está.
        val targets = HashMap<String, String>()
        files["xl/_rels/workbook.xml.rels"]?.let { xml ->
            parse(xml, onStart = { tag, a -> 
                if (tag == "Relationship") targets[a.getValue("Id") ?: return@parse] = sheetPath(a.getValue("Target") ?: return@parse)
            })
        }
        val sheets = mutableListOf<Pair<String, String>>()
        parse(workbook, onStart = { tag, a ->
            if (tag == "sheet") {
                val rid = (0 until a.length).firstOrNull { a.getQName(it).endsWith(":id") }?.let { a.getValue(it) }
                targets[rid]?.let { sheets += a.getValue("name").orEmpty() to it }
            }
        })
        val strings = files["xl/sharedStrings.xml"]?.let { readSharedStrings(it) }.orEmpty()
        val dateStyles = files["xl/styles.xml"]?.let { readDateStyles(it) }.orEmpty()
        return sheets.mapNotNull { (name, path) -> files[path]?.let { SheetTable(name, readSheet(it, strings, dateStyles)) } }
    }

    /**
     * Ruta de una hoja dentro del ZIP. Lo normal es que sea relativa a `xl/`, pero otros programas
     * la escriben desde la raíz («/xl/…»), con «xl/» delante o subiendo de carpeta («../xl/…»).
     */
    internal fun sheetPath(target: String): String {
        if (target.startsWith("/")) return target.drop(1)
        if (target.startsWith("xl/")) return target
        val parts = mutableListOf("xl")
        for (p in target.split('/')) when (p) {
            "", "." -> Unit
            ".." -> parts.removeLastOrNull()
            else -> parts += p
        }
        return parts.joinToString("/")
    }

    /** Excel guarda cada texto una sola vez en esta lista y en las celdas pone su posición. */
    private fun readSharedStrings(xml: ByteArray): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inText = false
        var phonetic = false
        parse(xml,
            onStart = { tag, _ ->
                when (tag) { "si" -> current.setLength(0); "rPh" -> phonetic = true; "t" -> inText = !phonetic }
            },
            onText = { if (inText) current.append(it) },
            onEnd = { tag ->
                when (tag) { "t" -> inText = false; "rPh" -> phonetic = false; "si" -> out += current.toString() }
            })
        return out
    }

    /** Para Excel una fecha es un número; solo el estilo de la celda dice que hay que verla como fecha. */
    private fun readDateStyles(xml: ByteArray): Set<Int> {
        val custom = HashSet<Int>()
        val result = HashSet<Int>()
        var inCellXfs = false
        var index = 0
        parse(xml,
            onStart = { tag, a ->
                when (tag) {
                    "numFmt" -> {
                        val code = a.getValue("formatCode").orEmpty().replace(Regex("\"[^\"]*\"|\\[[^]]*]"), "")
                        if (code.any { it in "dyDY" }) a.getValue("numFmtId")?.toIntOrNull()?.let { custom += it }
                    }
                    "cellXfs" -> inCellXfs = true
                    "xf" -> if (inCellXfs) {
                        val id = a.getValue("numFmtId")?.toIntOrNull() ?: 0
                        if (id in 14..17 || id == 22 || id in custom) result += index
                        index++
                    }
                }
            },
            onEnd = { if (it == "cellXfs") inCellXfs = false })
        return result
    }

    private fun readSheet(xml: ByteArray, strings: List<String>, dateStyles: Set<Int>): List<SheetRow> {
        val rows = mutableListOf<SheetRow>()
        var cells = mutableListOf<String>()
        var rowNumber = 0
        var column = 0
        var type = ""
        var style = 0
        val value = StringBuilder()
        var reading = false
        parse(xml,
            onStart = { tag, a ->
                when (tag) {
                    "row" -> {
                        rowNumber = a.getValue("r")?.toIntOrNull() ?: (rowNumber + 1)
                        cells = mutableListOf()
                        column = 0
                    }
                    "c" -> {
                        // Las celdas vacías no aparecen en el XML: la letra dice en qué columna va.
                        column = a.getValue("r")?.let { columnIndex(it) } ?: column
                        type = a.getValue("t").orEmpty()
                        style = a.getValue("s")?.toIntOrNull() ?: 0
                        value.setLength(0)
                    }
                    "v", "t" -> reading = true
                }
            },
            onText = { if (reading) value.append(it) },
            onEnd = { tag ->
                when (tag) {
                    "v", "t" -> reading = false
                    "c" -> {
                        val text = cellText(value.toString(), type, style in dateStyles, strings)
                        if (text.isNotEmpty() && column < 256) {
                            while (cells.size <= column) cells += ""
                            cells[column] = text
                        }
                        column++
                    }
                    "row" -> if (cells.any { it.isNotBlank() }) rows += SheetRow(rowNumber, cells)
                }
            })
        return rows
    }

    private fun cellText(raw: String, type: String, isDate: Boolean, strings: List<String>): String = when (type) {
        "s" -> raw.trim().toIntOrNull()?.let { strings.getOrNull(it) }.orEmpty()
        "str", "inlineStr" -> raw
        "b", "e" -> "" // verdadero/falso y errores como #¡REF!: no son datos de un libro
        else -> {
            val number = raw.toDoubleOrNull()
            when {
                number == null -> raw
                isDate && number in 1.0..2_958_465.0 -> LocalDate.of(1899, 12, 30).plusDays(number.toLong()).toString()
                number % 1.0 == 0.0 && kotlin.math.abs(number) < 1e15 -> number.toLong().toString() // «5.0» → «5»
                else -> raw
            }
        }
    }

    /** "C12" → 2 (la A es la 0). */
    internal fun columnIndex(ref: String): Int =
        ref.takeWhile { it.isLetter() }.uppercase().fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) } - 1

    private fun parse(xml: ByteArray, onStart: (String, Attributes) -> Unit = { _, _ -> }, onText: (String) -> Unit = {}, onEnd: (String) -> Unit = {}) {
        val handler = object : DefaultHandler2() {
            override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) = onStart(qName.substringAfter(':'), a)
            override fun characters(ch: CharArray, start: Int, length: Int) = onText(String(ch, start, length))
            override fun endElement(uri: String?, localName: String?, qName: String) = onEnd(qName.substringAfter(':'))

            // Un .xlsx nunca trae DOCTYPE. Si aparece es para definir entidades, y con unas pocas
            // que se llaman entre sí («billion laughs») un fichero de 1 KB ocupa gigas en memoria.
            override fun startDTD(name: String?, publicId: String?, systemId: String?) = throw SAXException("DOCTYPE no permitido")

            // Un XML puede pedir que se cargue otro fichero u otra web. Se le responde con nada.
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
        }
        try {
            val parser = newParser()
            parser.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
            parser.parse(ByteArrayInputStream(xml), handler)
        } catch (e: SAXException) {
            throw IOException("El fichero está dañado", e)
        }
    }

    /**
     * El lector de XML de Android (Expat) no conoce estas dos opciones, y no protesta al pedirlas
     * sino al crear el lector. Por eso va todo dentro del mismo `runCatching`, con el lector normal
     * como alternativa; ahí la protección es `startDTD`, que funciona en los dos.
     */
    private fun newParser(): SAXParser = runCatching {
        SAXParserFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newSAXParser()
    }.getOrElse { SAXParserFactory.newInstance().newSAXParser() }

    // ------------------------------------------------------------------
    // CSV
    // ------------------------------------------------------------------

    /** Los CSV modernos van en UTF-8, pero el Excel de Windows todavía guarda muchos en windows-1252. */
    internal fun decode(bytes: ByteArray): String {
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
        return text.removePrefix("\uFEFF")
    }

    internal fun readCsv(text: String): List<SheetRow> {
        // El separador depende del idioma del Excel: en español suele ser «;». Gana el que más
        // sale en la primera línea.
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val separator = listOf(';', ',', '\t').maxBy { s -> firstLine.count { it == s } }

        val rows = mutableListOf<SheetRow>()
        var cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var number = 1
        fun endRow() {
            cells += cell.toString(); cell.setLength(0)
            if (cells.any { it.isNotBlank() }) rows += SheetRow(number, cells)
            cells = mutableListOf()
            number++
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ } // "" = una comilla
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isEmpty() -> quoted = true
                c == separator -> { cells += cell.toString(); cell.setLength(0) }
                c == '\r' -> Unit
                c == '\n' -> endRow()
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || cells.isNotEmpty()) endRow()
        return rows
    }
}
