package com.example.investcalc.marketdata

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

@Entity
@Table(name = "candle")
class CandleEntity(
    @Column(nullable = false, length = 20) var ticker: String,
    @Column(name = "trade_date", nullable = false) var date: LocalDate,
    @Column(nullable = false) var open: BigDecimal,
    @Column(nullable = false) var high: BigDecimal,
    @Column(nullable = false) var low: BigDecimal,
    @Column(nullable = false) var close: BigDecimal,
    @Column(nullable = false) var volume: Long,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

@Entity
@Table(name = "ticker_metadata")
class TickerEntity(
    @Id @Column(length = 20) var ticker: String,
    @Column(nullable = false) var name: String,
    @Column(length = 50) var sector: String? = null,
    @Column(length = 10) var currency: String? = "RUB",
    @Column(length = 20) var isin: String? = null,
    @Column(name = "updated_at", nullable = false) var updatedAt: Instant = Instant.now(),
)

interface CandleRepository : JpaRepository<CandleEntity, Long> {
    fun findByTickerAndDateBetweenOrderByDateAsc(ticker: String, from: LocalDate, to: LocalDate): List<CandleEntity>
}

interface TickerRepository : JpaRepository<TickerEntity, String> {
    @Query(
        "select t from TickerEntity t where lower(t.ticker) like lower(concat('%', :q, '%')) " +
            "or lower(t.name) like lower(concat('%', :q, '%')) order by t.ticker"
    )
    fun search(@Param("q") q: String): List<TickerEntity>
}
