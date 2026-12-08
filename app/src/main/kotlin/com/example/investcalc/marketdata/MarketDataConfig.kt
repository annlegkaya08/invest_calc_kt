package com.example.investcalc.marketdata

import com.example.investcalc.core.AnalysisService
import com.example.investcalc.core.MarketDataProvider
import com.example.investcalc.core.MockMarketData
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.client.RestClient

//по умолчанию проксируются (CGLIB)
@Configuration
class MarketDataConfig {

    @Bean
    fun marketData(
        //по умолчанию не лезем в сеть, безопасный mock
        @Value("\${marketdata.provider:mock}") provider: String,
        @Value("\${marketdata.moex.base-url}") baseUrl: String,
        @Value("\${marketdata.moex.max-attempts:3}") attempts: Int,
        @Value("\${marketdata.moex.backoff-ms:500}") backoff: Long,
        candles: CandleRepository,
        tickers: TickerRepository,
        tx: TransactionTemplate,
    ): MarketDataProvider = when (provider.lowercase()) {
        "moex" -> {
            val factory = SimpleClientHttpRequestFactory().apply { setConnectTimeout(5_000); setReadTimeout(30_000) }

            //TODO() RestClient как бин(?)
            val http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build()
            CachingMarketData(MoexMarketData(http, attempts, backoff), candles, tickers, tx)
        }
        "mock" -> MockMarketData()
        else -> error("marketdata.provider must be 'mock' or 'moex', got '$provider'")
    }

    @Bean
    fun analysisService(market: MarketDataProvider) = AnalysisService(market)
}