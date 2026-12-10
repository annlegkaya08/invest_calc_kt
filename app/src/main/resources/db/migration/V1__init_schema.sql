CREATE TABLE candle (
    id          BIGSERIAL PRIMARY KEY,
    ticker      VARCHAR(20)    NOT NULL,
    trade_date  DATE           NOT NULL,
    open        NUMERIC(18, 6) NOT NULL,
    high        NUMERIC(18, 6) NOT NULL,
    low         NUMERIC(18, 6) NOT NULL,
    close       NUMERIC(18, 6) NOT NULL,
    volume      BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uq_candle_ticker_date UNIQUE (ticker, trade_date)
);
CREATE INDEX idx_candle_ticker_date ON candle (ticker, trade_date);

CREATE TABLE ticker_metadata (
    ticker      VARCHAR(20)  PRIMARY KEY,
    name        VARCHAR(255) NOT NULL,
    sector      VARCHAR(50),
    currency    VARCHAR(10)  DEFAULT 'RUB',
    isin        VARCHAR(20),
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_ticker_metadata_sector ON ticker_metadata (sector);
