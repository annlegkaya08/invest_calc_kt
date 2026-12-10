package com.example.investcalc.report

import com.example.investcalc.core.AnalysisResult
import com.lowagie.text.Document
import com.lowagie.text.Element
import com.lowagie.text.FontFactory
import com.lowagie.text.PageSize
import com.lowagie.text.Paragraph
import com.lowagie.text.Phrase
import com.lowagie.text.pdf.PdfPCell
import com.lowagie.text.pdf.PdfPTable
import com.lowagie.text.pdf.PdfWriter
import java.io.ByteArrayOutputStream
import java.math.BigDecimal

object PdfReport {
    private val h1 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18f)
    private val h2 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13f)
    private val body = FontFactory.getFont(FontFactory.HELVETICA, 10f)
    private val bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10f)

    fun render(r: AnalysisResult): ByteArray {
        val out = ByteArrayOutputStream()
        val doc = Document(PageSize.A4, 40f, 40f, 40f, 40f)
        PdfWriter.getInstance(doc, out)
        doc.open()
        val d = r.diversification
        val b = r.backtest
        val k = r.risk

        doc.add(Paragraph("Investment Report", h1))
        doc.add(Paragraph("Period ${r.periodFrom} to ${r.periodTo} · strategy ${b.strategy} · capital ${r.request.initialCapital}", body))
        r.warnings.forEach { doc.add(Paragraph("Warning: ${it.message}", body)) }

        section(doc, "1. Diversification")
        doc.add(Paragraph("HHI ${d.hhi} (${d.concentrationLevel}) · effective sectors ${d.effectiveSectorCount} · top-1 ${pct(d.top1Share)} · top-3 ${pct(d.top3Share)}", body))
        table(doc, listOf("Sector", "Weight", "Positions"), d.sectorAllocations.map { listOf(it.displayName, pct(it.weight), it.positionCount.toString()) })
        table(doc, listOf("Ticker", "Current", "Suggested"), r.request.positions.map {
            listOf(it.symbol, pct(it.weight), pct(d.suggestedWeights[it.symbol] ?: BigDecimal.ZERO))
        })
        d.recommendations.forEach { doc.add(Paragraph("[${it.severity}] ${it.message}", body)) }

        section(doc, "2. Backtest")
        table(doc, listOf("Metric", "Value"), listOf(
            listOf("Final capital", b.finalCapital.toPlainString()),
            listOf("Total return", "${b.totalReturnPct}%"),
            listOf("Max drawdown", "${b.maxDrawdownPct}%"),
            listOf("Trades", b.totalTrades.toString()),
            listOf("Commission", b.totalCommission.toPlainString()),
        ))

        section(doc, "3. Risk (VaR)")
        doc.add(Paragraph("Confidence ${k.confidenceLevel} · ${k.horizonDays} day(s) · ${k.observations} observations", body))
        if (k.historical == null || k.parametric == null) {
            doc.add(Paragraph(k.note ?: "No data.", body))
        } else {
            table(doc, listOf("Method", "VaR", "VaR %", "ES", "ES %"), listOf(
                listOf("Historical", k.historical!!.varAmount.toPlainString(), "${k.historical!!.varPct}%", k.historical!!.esAmount.toPlainString(), "${k.historical!!.esPct}%"),
                listOf("Parametric", k.parametric!!.varAmount.toPlainString(), "${k.parametric!!.varPct}%", k.parametric!!.esAmount.toPlainString(), "${k.parametric!!.esPct}%"),
            ))
        }
        doc.close()
        return out.toByteArray()
    }

    private fun pct(v: BigDecimal) = "${v.multiply(BigDecimal(100)).setScale(2, java.math.RoundingMode.HALF_UP)}%"

    private fun section(doc: Document, title: String) {
        doc.add(Paragraph(" ", body))
        doc.add(Paragraph(title, h2))
    }

    private fun table(doc: Document, header: List<String>, rows: List<List<String>>) {
        if (rows.isEmpty()) return
        val t = PdfPTable(header.size).apply { widthPercentage = 100f }
        header.forEach { t.addCell(PdfPCell(Phrase(it, bold)).apply { backgroundColor = java.awt.Color(0xEE, 0xEE, 0xEE) }) }
        rows.forEach { row -> row.forEachIndexed { i, c ->
            t.addCell(PdfPCell(Phrase(c, body)).apply { if (i > 0) horizontalAlignment = Element.ALIGN_RIGHT })
        } }
        // OpenPDF 1.3.40 does not expose PdfPTable spacing as settable properties in Kotlin, so space the table with paragraphs.
        doc.add(Paragraph(" ", body))
        doc.add(t)
        doc.add(Paragraph(" ", body))
    }
}
