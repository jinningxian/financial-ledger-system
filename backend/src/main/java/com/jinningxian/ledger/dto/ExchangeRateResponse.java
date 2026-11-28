package com.jinningxian.ledger.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ExchangeRateResponse {
    private LocalDate date;
    private String base;
    private String quote;
    private BigDecimal rate;
}
