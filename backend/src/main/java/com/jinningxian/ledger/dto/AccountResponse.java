package com.jinningxian.ledger.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class AccountResponse {

    private Long accountId;

    private String accountName;

    private List<AccountBalanceResponse> balances;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
