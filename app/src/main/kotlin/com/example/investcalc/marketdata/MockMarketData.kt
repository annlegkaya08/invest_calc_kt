package com.example.investcalc.marketdata

import com.example.investcalc.core.Candle
import com.example.investcalc.core.MarketDataProvider
import com.example.investcalc.core.TickerInfo
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Random

class MockMarketData : MarketDataProvider {
    private val meta = listOf(
        TickerInfo("SBER", "Sberbank", "FINANCE"), TickerInfo("VTBR", "VTB", "FINANCE"),
        TickerInfo("GAZP", "Gazprom", "OIL_GAS"), TickerInfo("LKOH", "Lukoil", "OIL_GAS"),
        TickerInfo("ROSN", "Rosneft", "OIL_GAS"), TickerInfo("TATN", "Tatneft", "OIL_GAS"),
        TickerInfo("YNDX", "Yandex", "IT"), TickerInfo("GMKN", "Nornickel", "METALS"),
        TickerInfo("ALRS", "Alrosa", "METALS"), TickerInfo("MGNT", "Magnit", "RETAIL"),
    ).associateBy { it.ticker }

    override fun candles(ticker: String, from: LocalDate, to: LocalDate): List<Candle> {
        val key = ticker.uppercase()
        if (key !in meta) return emptyList()
        val rnd = Random(key.hashCode().toLong())
        var price = 100.0 + rnd.nextDouble() * 300
        val anchor = LocalDate.of(2000, 1, 3)
        val out = ArrayList<Candle>()
        var d = anchor
        while (!d.isAfter(to)) {
            if (d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY) {
                val change = (rnd.nextDouble() - 0.5) * 0.05
                val open = price
                price = (price * (1 + change)).coerceAtLeast(1.0)
                if (!d.isBefore(from)) {
                    out += Candle(
                        key, d, bd(open), bd(maxOf(open, price) * 1.005), bd(minOf(open, price) * 0.995), bd(price),
                        100_000 + rnd.nextInt(5_000_000).toLong(),
                    )
                }
            }
            d = d.plusDays(1)
        }
        return out
    }

    private fun bd(v: Double) = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP)

    override fun tickerInfo(ticker: String) = meta[ticker.uppercase()]

    override fun search(query: String): List<TickerInfo> {
        val q = query.lowercase()
        return meta.values.filter { it.ticker.lowercase().contains(q) || it.name.lowercase().contains(q) }
    }
}
