package com.jinningxian.ledger.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {
    @Value("${external-service.exchange-rate.base-url}")
    private String baseUrl;

    @Value("${external-service.exchange-rate.connect-timeout}")
    private int connectTimeout;

    @Value("${external-service.exchange-rate.read-timeout}")
    private int readTimeout;

    @Bean
    public RestClient exchangeRateRestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();

        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }
}
