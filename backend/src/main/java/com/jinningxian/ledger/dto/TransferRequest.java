package com.jinningxian.ledger.dto;

import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class TransferRequest {

    @NotNull
    @Positive
    private Long senderAccountId;

    @NotNull
    @Positive
    private Long receiverAccountId;

    @NotNull
    @Positive
    @Digits(integer = 20, fraction = 8)
    private BigDecimal sourceAmount;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}")
    private String sourceCurrencyCode;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}")
    private String destinationCurrencyCode;
}
