package com.example.investcalc.core

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class AnalysisResult(
    val generatedAt: Instant,
    val request: AnalysisRequest,
    val periodFrom: LocalDate,
    val periodTo: LocalDate,
    val diversification: DiversificationResult,
    val backtest: BacktestResult,
    val risk: RiskResult,
    val warnings: List<Notice>,
)

val MOSCOW: ZoneId = ZoneId.of("Europe/Moscow")

class InvalidRequestException(val problems: List<String>) : IllegalArgumentException(problems.joinToString("; "))


class AnalysisService(
    private val market: MarketDataProvider,
    private val clock: Clock = Clock.system(MOSCOW), // MOEX trades in Moscow time; same as the Java DateUtils
    private val backtestEngine: BacktestEngine = BacktestEngine(),
    private val riskCalculator: RiskCalculator = RiskCalculator(),
) {
    fun analyze(request: AnalysisRequest): AnalysisResult {
        val problems = request.validate()
        if (problems.isNotEmpty()) throw InvalidRequestException(problems)
        val strategy = Strategies.create(request.strategy)

        val to = LocalDate.now(clock)
        val from = to.minusMonths(request.periodMonths.toLong())

        //Свечи шэрятся через бэктест
        val candles = request.positions.associate { it.symbol to market.candles(it.symbol, from, to) }
        val warnings = candles.filterValues { it.isEmpty() }.keys.map {
            Notice("NO_MARKET_DATA", mapOf("ticker" to it), "No market data for $it — excluded from backtest and VaR.")
        }

        val diversification = DiversificationAnalyzer { t -> Sector.fromCode(market.tickerInfo(t)?.sector) }.analyze(request)
        val backtest = backtestEngine.run(strategy, request.positions, request.initialCapital, candles)
        val risk = riskCalculator.calculate(request.positions, request.initialCapital, candles)

        return AnalysisResult(clock.instant(), request, from, to, diversification, backtest, risk, warnings)
    }
}
