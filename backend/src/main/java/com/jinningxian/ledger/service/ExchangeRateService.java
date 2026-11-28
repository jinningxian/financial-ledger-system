package com.jinningxian.ledger.service;

import com.jinningxian.ledger.client.ExchangeRateClient;
import com.jinningxian.ledger.dto.ExchangeRateResponse;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.exception.TransferException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

@Service
public class ExchangeRateService {

    private final ExchangeRateClient exchangeRateClient;

    public ExchangeRateService(ExchangeRateClient exchangeRateClient) {
        this.exchangeRateClient = exchangeRateClient;
    }

    public BigDecimal getExchangeRate(String sourceCurrencyCode,
                                      String destinationCurrencyCode) {
        validateCurrency(sourceCurrencyCode);
        validateCurrency(destinationCurrencyCode);

        if(sourceCurrencyCode.equals(destinationCurrencyCode)) {
            return BigDecimal.ONE;
        }

        ExchangeRateResponse response = exchangeRateClient.getExchangeRate(sourceCurrencyCode, destinationCurrencyCode);

        if(response == null || response.getRate() == null ||  response.getRate().compareTo(BigDecimal.ZERO) <= 0
        || !sourceCurrencyCode.equals(response.getBase()) || !destinationCurrencyCode.equals(response.getQuote())) {
            throw new TransferException(
                    ErrorCode.INVALID_EXCHANGE_RATE,
                    "Invalid exchange rate response"
            );
        }

        BigDecimal rate = response.getRate().setScale(12, RoundingMode.HALF_EVEN);

        if(rate.compareTo(BigDecimal.ZERO) <= 0 || rate.precision() > 28) {
            throw new TransferException(
                    ErrorCode.INVALID_EXCHANGE_RATE,
                    "Invalid exchange rate precision"
            );
        }
        return rate;
    }

    private void validateCurrency(String currencyCode) {
        if(currencyCode == null || currencyCode.isEmpty()){
            throw new TransferException(
                    ErrorCode.INVALID_CURRENCY,
                    "Currency code is null or empty"
            );
        }
        try {
            Currency.getInstance(currencyCode);
        } catch (IllegalArgumentException e) {
            throw new TransferException(
                    ErrorCode.INVALID_CURRENCY,
                    "Invalid currency code: " + currencyCode
            );
        }
    }
}
