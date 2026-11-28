package com.jinningxian.ledger.client;

import com.jinningxian.ledger.dto.ExchangeRateResponse;
import com.jinningxian.ledger.enums.ErrorCode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.jinningxian.ledger.exception.TransferException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class ExchangeRateClient {

    private final RestClient restClient;

    public ExchangeRateClient(@Qualifier("exchangeRateRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public ExchangeRateResponse getExchangeRate(String sourceCurrencyCode, String destinationCurrencyCode) {
        try {
            return restClient.get().uri("/{base}/{quote}", sourceCurrencyCode, destinationCurrencyCode)
                    .retrieve()
                    .body(ExchangeRateResponse.class);
        }catch (RestClientResponseException ex){

            if(ex.getStatusCode().value() == 422){
                throw new TransferException(
                        ErrorCode.UNSUPPORTED_CURRENCY,
                        "Unsupported currency code pair: " + sourceCurrencyCode + "/" + destinationCurrencyCode
                );
            }
            throw new TransferException(
                    ErrorCode.EXCHANGE_RATE_UNAVAILABLE,
                    "Unable to retrieve exchange rate"
            );
        }
        catch (RestClientException ex) {
            throw new TransferException(
                    ErrorCode.EXCHANGE_RATE_UNAVAILABLE,
                    "Unable to retrieve exchange rate"
            );
        }
    }
}
