package com.example.investcalc.marketdata

import com.example.investcalc.core.Candle
import com.example.investcalc.core.MarketDataProvider
import com.example.investcalc.core.MoexCatalog
import com.example.investcalc.core.Sector
import com.example.investcalc.core.TickerInfo
import com.fasterxml.jackson.databind.JsonNode
import org.slf4j.LoggerFactory
import org.springframework.web.client.RestClient
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

class MoexMarketData(
    private val http: RestClient,
    private val maxAttempts: Int = 3,
    private val backoffMs: Long = 500,
) : MarketDataProvider {
    private val log = LoggerFactory.getLogger(javaClass)

    private val sectorIndices = mapOf(
        "MOEXOG" to "OIL_GAS", "MOEXFN" to "FINANCE", "MOEXMM" to "METALS", "MOEXIT" to "IT",
        "MOEXCN" to "CONSUMER", "MOEXEU" to "UTILITIES", "MOEXCH" to "CHEMICALS", "MOEXTN" to "TRANSPORT",
        "MOEXRE" to "REAL_ESTATE", "MOEXTE" to "TELECOM", "MOEXSC" to "MATERIALS",
    )

    @Volatile private var sectorCache: Pair<Instant, Map<String, String>>? = null

    private val instruments = ConcurrentHashMap<String, Instrument>()

    private data class Instrument(
        val name: String,
        val isin: String?,
        val currency: String,
        val bond: Boolean,
        val faceValue: BigDecimal,
    )

    private fun <T> retry(label: String, block: () -> T): T {
        var last: Exception? = null
        repeat(maxAttempts) { attempt ->
            try { return block() } catch (e: Exception) {
                last = e
                log.warn("MOEX {} failed (attempt {}/{}): {}", label, attempt + 1, maxAttempts, e.message)
                if (attempt < maxAttempts - 1) Thread.sleep(backoffMs * (attempt + 1))
            }
        }
        throw last!!
    }

    private fun get(path: String): JsonNode? = http.get().uri(path).retrieve().body(JsonNode::class.java)

    private fun rows(root: JsonNode?, block: String): List<Map<String, JsonNode>> {
        val b = root?.path(block) ?: return emptyList()
        val cols = b.path("columns").map { it.asText() }
        return b.path("data").map { row -> cols.indices.associate { cols[it] to row[it] } }
    }

    private fun instrument(secid: String): Instrument? {
        instruments[secid]?.let { return it }
        val root = try { retry("info-$secid") { get("/securities/$secid.json?iss.meta=off") } } catch (e: Exception) { return null }
        val fields = root?.path("description")?.path("data")?.filter { it.isArray && it.size() >= 3 }
            ?.associate { it[0].asText() to it[2].asText() }.orEmpty()
        if (fields.isEmpty()) return null
        val boards = rows(root, "boards").mapNotNull { it["boardid"]?.asText() }
        val info = Instrument(
            name = fields["SHORTNAME"] ?: fields["NAME"] ?: secid,
            isin = fields["ISIN"],
            currency = fields["FACEUNIT"] ?: "RUB",
            bond = boards.any { it in BOND_BOARDS },
            faceValue = fields["FACEVALUE"]?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: DEFAULT_FACE_VALUE,
        )
        instruments[secid] = info
        return info
    }

    override fun candles(ticker: String, from: LocalDate, to: LocalDate): List<Candle> {
        val secid = ticker.trim().uppercase()
        val bond = instrument(secid)?.takeIf { it.bond }
        val market = if (bond != null) "bonds" else "shares"
        val all = ArrayList<Candle>()
        var start = 0
        while (true) {
            val path = "/engines/stock/markets/$market/securities/$secid/candles.json?from=$from&till=$to&interval=24&start=$start"
            val page = try {
                rows(retry("candles-$secid-$start") { get(path) }, "candles")
            } catch (e: Exception) {
                throw MarketDataUnavailable("MOEX candles request failed for $secid: ${e.message}", e)
            }
            page.forEach { r ->
                val date = r["begin"]?.asText()?.take(10)?.let(LocalDate::parse) ?: return@forEach
                fun n(k: String) = toMoney(bond, r[k]?.takeIf { !it.isNull }?.decimalValue() ?: BigDecimal.ZERO)
                all += Candle(secid, date, n("open"), n("high"), n("low"), n("close"), r["volume"]?.asLong(0) ?: 0)
            }
            if (page.size < PAGE_SIZE) break
            start += PAGE_SIZE
        }
        return all.sortedBy { it.date }
    }

    private fun toMoney(bond: Instrument?, quote: BigDecimal): BigDecimal =
        if (bond == null) quote else quote.multiply(bond.faceValue).divide(HUNDRED, MONEY_SCALE, RoundingMode.HALF_UP)

    override fun tickerInfo(ticker: String): TickerInfo? {
        val secid = ticker.trim().uppercase()
        val info = instrument(secid) ?: return null
        val sector = if (info.bond) Sector.BONDS.name else sectorMap()[secid] ?: MoexCatalog.sectorOf(secid) ?: "UNKNOWN"
        return TickerInfo(secid, info.name, sector, info.currency, info.isin)
    }

    override fun search(query: String): List<TickerInfo> {
        val root = try {
            retry("search") { get("/securities.json?q=${URLEncoder.encode(query, Charsets.UTF_8)}&iss.meta=off") }
        } catch (e: Exception) { return emptyList() }
        val sectors = sectorMap()
        return rows(root, "securities")
            .mapNotNull { r ->
                val id = r["secid"]?.asText()?.takeIf { it.length <= 20 } ?: return@mapNotNull null
                val bond = r["boardid"]?.asText()?.let { it in BOND_BOARDS } == true
                val sector = if (bond) Sector.BONDS.name else (sectors[id] ?: MoexCatalog.sectorOf(id) ?: "UNKNOWN")
                TickerInfo(id, r["shortname"]?.asText() ?: id, sector)
            }
            .distinctBy { it.ticker }
            .take(15)
    }

    private fun sectorMap(): Map<String, String> {
        sectorCache?.let { (at, map) -> if (ChronoUnit.HOURS.between(at, Instant.now()) < SECTOR_TTL_HOURS) return map }
        val map = HashMap<String, String>()
        sectorIndices.forEach { (index, sector) ->
            try {
                val root = retry("index-$index") {
                    get("/statistics/engines/stock/markets/index/analytics/$index.json?iss.meta=off&iss.only=analytics&limit=100")
                }
                rows(root, "analytics").forEach { r ->
                    val t = (r["ticker"] ?: r["secid"])?.asText()?.uppercase()
                    if (!t.isNullOrBlank() && t != index) map.putIfAbsent(t, sector)
                }
            } catch (e: Exception) {
                log.warn("Could not load sector index {}: {}", index, e.message)
            }
        }
        sectorCache = Instant.now() to map
        return map
    }

    companion object {
        const val PAGE_SIZE = 500
        const val SECTOR_TTL_HOURS = 12L
        val BOND_BOARDS = setOf("TQOB", "TQCB", "TQIR", "TQOD", "TQOE")
        private val DEFAULT_FACE_VALUE = BigDecimal(1000)
        private val HUNDRED = BigDecimal(100)
        private const val MONEY_SCALE = 2
    }
}

class MarketDataUnavailable(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
