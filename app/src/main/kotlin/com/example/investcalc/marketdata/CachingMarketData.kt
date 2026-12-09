package com.example.investcalc.marketdata

import com.example.investcalc.core.Candle
import com.example.investcalc.core.MarketDataProvider
import com.example.investcalc.core.TickerInfo
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.LocalDate

class CachingMarketData(
    private val delegate: MarketDataProvider,
    private val candles: CandleRepository,
    private val tickers: TickerRepository,
    private val tx: TransactionTemplate, //для обработки гонок при вставке
) : MarketDataProvider {

    override fun candles(ticker: String, from: LocalDate, to: LocalDate): List<Candle> {
        val key = ticker.trim().uppercase()
        val cached = candles.findByTickerAndDateBetweenOrderByDateAsc(key, from, to).map { it.toCore() }
        if (covers(cached, from, to)) return cached

        val fresh = delegate.candles(key, from, to)
        if (fresh.isEmpty()) return cached
        val known = cached.mapTo(HashSet()) { it.date }
        val toSave = fresh.filter { it.date !in known }
        //декомпозиция. какие даты из свежих данных ещё не лежат в кэше
        if (toSave.isNotEmpty()) try {
            tx.executeWithoutResult {
                candles.saveAll(toSave.map { CandleEntity(it.ticker, it.date, it.open, it.high, it.low, it.close, it.volume) })
            }
        } catch (e: DataIntegrityViolationException) {
        }
        return (cached + toSave).sortedBy { it.date }
    }

    private fun covers(c: List<Candle>, from: LocalDate, to: LocalDate): Boolean {
        if (c.isEmpty()) return false
        val days = (to.toEpochDay() - from.toEpochDay() + 1).coerceAtLeast(1)
        return !c.first().date.isAfter(from.plusDays(5)) && !c.last().date.isBefore(to.minusDays(5)) &&
            c.size >= (days * 0.65).toLong().coerceAtLeast(1)
    }

    //кэш метаданных тикера
    override fun tickerInfo(ticker: String): TickerInfo? {
        val key = ticker.trim().uppercase()
        val stored = tickers.findById(key).orElse(null)
        if (stored != null && stored.sector.isKnownSector()) return stored.toCore()

        val info = delegate.tickerInfo(key) ?: return stored?.toCore()
        tx.executeWithoutResult {
            tickers.save(TickerEntity(key, info.name, info.sector, info.currency, info.isin, Instant.now()))
        }
        return info
    }

    private fun String?.isKnownSector() = !isNullOrBlank() && !equals("UNKNOWN", ignoreCase = true)

    override fun search(query: String): List<TickerInfo> =
        tickers.search(query).take(15).map { it.toCore() }.ifEmpty { delegate.search(query) }
    //конвертеры entity в домен
    private fun CandleEntity.toCore() = Candle(ticker, date, open, high, low, close, volume)
    private fun TickerEntity.toCore() = TickerInfo(ticker, name, sector ?: "UNKNOWN", currency ?: "RUB", isin)
}
