package com.example.investcalc.web

import com.example.investcalc.core.AnalysisRequest
import com.example.investcalc.core.AnalysisResult
import com.example.investcalc.core.AnalysisService
import com.example.investcalc.core.MarketDataProvider
import com.example.investcalc.core.MarkdownReport
import com.example.investcalc.core.Strategies
import com.example.investcalc.core.TickerInfo
import com.example.investcalc.report.PdfReport
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@RestController
@RequestMapping("/api/v1")
class AnalysisController(
    private val analysis: AnalysisService,
    private val market: MarketDataProvider,
) {
    @PostMapping("/analysis")
    fun analyze(@RequestBody request: AnalysisRequest): AnalysisResult = analysis.analyze(request)

    @PostMapping("/analysis/export")
    fun export(
        @RequestBody request: AnalysisRequest,
        @RequestParam(name = "format", defaultValue = "md") format: String,
    ): ResponseEntity<ByteArray> {
        val result = analysis.analyze(request)
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(ZoneOffset.UTC).format(result.generatedAt)
        val (bytes, type, ext) = when (format.lowercase()) {
            "md", "markdown" -> Triple(MarkdownReport.render(result).toByteArray(), MediaType("text", "markdown", Charsets.UTF_8), "md")
            "pdf" -> Triple(PdfReport.render(result), MediaType.APPLICATION_PDF, "pdf")
            else -> throw UnsupportedFormat(format)
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("investment-report-$stamp.$ext").build().toString())
            .contentType(type)
            .body(bytes)
    }

    @GetMapping("/tickers")
    fun tickers(@RequestParam(name = "q", defaultValue = "") q: String): List<TickerInfo> =
        if (q.isBlank()) emptyList() else market.search(q.trim())

    @GetMapping("/strategies")
    fun strategies(): List<String> = Strategies.supported
}

class UnsupportedFormat(format: String) : IllegalArgumentException("Unsupported format '$format'. Use md or pdf.")
