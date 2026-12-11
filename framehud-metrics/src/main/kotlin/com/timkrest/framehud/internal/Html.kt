// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

internal fun buildHtmlBody(build: HtmlScope.() -> Unit): String {
    val out = StringBuilder()
    HtmlScope(out).build()
    return out.toString()
}

internal class HtmlScope(private val out: StringBuilder) {

    fun header(title: String, meta: String) {
        out.appendLine("<header>")
        out.appendLine("<h1>${escapeHtml(title)}</h1>")
        paragraph("meta", meta)
        out.appendLine("</header>")
    }

    fun section(heading: String, build: HtmlScope.() -> Unit) {
        out.appendLine("<section>")
        out.appendLine("<h2>${escapeHtml(heading)}</h2>")
        build()
        out.appendLine("</section>")
    }

    fun tiles(build: TileScope.() -> Unit) {
        out.appendLine("""<section class="tiles">""")
        TileScope(out).build()
        out.appendLine("</section>")
    }

    fun table(build: TableScope.() -> Unit) {
        out.appendLine("<table>")
        TableScope(out).build()
        out.appendLine("</table>")
    }

    fun list(build: ListScope.() -> Unit) {
        out.appendLine("<ul>")
        ListScope(out).build()
        out.appendLine("</ul>")
    }

    fun meta(text: String) = paragraph("meta", text)

    fun caution(text: String) = paragraph("caution", text)

    fun footer(text: String) {
        out.appendLine("<footer>${escapeHtml(text)}</footer>")
    }

    fun markup(value: String) {
        out.append(value)
    }

    private fun paragraph(cssClass: String, text: String) {
        out.appendLine("""<p class="$cssClass">${escapeHtml(text)}</p>""")
    }
}

internal class TileScope(private val out: StringBuilder) {

    fun tile(value: String, label: String) {
        out.appendLine(
            """<div class="tile"><strong>${escapeHtml(value)}</strong><span>${escapeHtml(label)}</span></div>""",
        )
    }
}

internal class TableScope(private val out: StringBuilder) {

    fun headings(vararg cells: String) {
        out.appendLine(cells.joinToString(separator = "", prefix = "<tr>", postfix = "</tr>") { "<th>${escapeHtml(it)}</th>" })
    }

    fun row(label: String, vararg values: String) {
        out.append("<tr><th>${escapeHtml(label)}</th>")
        appendCells(values)
    }

    fun cells(vararg values: String) {
        out.append("<tr>")
        appendCells(values)
    }

    fun chipRow(label: String, chips: List<String>) {
        val codes = chips.joinToString(separator = " ") { "<code>${escapeHtml(it)}</code>" }
        out.appendLine("<tr><th>${escapeHtml(label)}</th><td>$codes</td></tr>")
    }

    private fun appendCells(values: Array<out String>) {
        out.appendLine(values.joinToString(separator = "", postfix = "</tr>") { "<td>${escapeHtml(it)}</td>" })
    }
}

internal class ListScope(private val out: StringBuilder) {

    fun item(text: String) {
        out.appendLine("<li>${escapeHtml(text)}</li>")
    }
}

internal fun escapeHtml(value: String): String = buildString(value.length) {
    for (char in value) {
        when (char) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(char)
        }
    }
}
