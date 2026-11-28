package com.jinningxian.ledger.mapper;

import com.jinningxian.ledger.dto.AccountBalanceResponse;
import com.jinningxian.ledger.dto.AccountResponse;
import com.jinningxian.ledger.entity.Account;
import com.jinningxian.ledger.entity.AccountBalance;

import java.util.List;

public class AccountMapper {

    public static AccountResponse toAccountResponse(Account account, List<AccountBalance> accountBalances) {

        AccountResponse accountResponse = new AccountResponse();

        accountResponse.setAccountId(account.getId());
        accountResponse.setAccountName(account.getAccountName());

        accountResponse.setCreatedAt(account.getCreatedAt());
        accountResponse.setUpdatedAt(account.getUpdatedAt());

        accountResponse.setBalances(accountBalances.stream()
                .map(AccountMapper::toAccountBalanceResponse)
                .toList());

        return  accountResponse;
    }

    public static AccountBalanceResponse toAccountBalanceResponse(AccountBalance accountBalance) {
        AccountBalanceResponse accountBalanceResponse = new AccountBalanceResponse();

        accountBalanceResponse.setCurrencyCode(accountBalance.getId().getCurrencyCode());

        accountBalanceResponse.setOpeningBalance(accountBalance.getOpeningBalance());

        accountBalanceResponse.setLedgerBalance(accountBalance.getLedgerBalance());

        accountBalanceResponse.setAvailableBalance(accountBalance.getAvailableBalance());

        accountBalanceResponse.setHeldBalance(
                accountBalance.getLedgerBalance().subtract(
                        accountBalance.getAvailableBalance())
        );

        return accountBalanceResponse;
    }
}
