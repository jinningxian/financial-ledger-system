package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.AccountResponse;
import com.jinningxian.ledger.dto.TransactionResponse;
import com.jinningxian.ledger.entity.Account;
import com.jinningxian.ledger.entity.AccountBalance;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.mapper.AccountMapper;
import com.jinningxian.ledger.mapper.TransactionMapper;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import com.jinningxian.ledger.repository.AccountRepository;
import com.jinningxian.ledger.repository.TransactionRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final AccountBalanceRepository accountBalanceRepository;
    private final TransactionRepository transactionRepository;

    public AccountService(AccountRepository accountRepository,
                          AccountBalanceRepository accountBalanceRepository,
                          TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.accountBalanceRepository = accountBalanceRepository;
        this.transactionRepository = transactionRepository;
    }

    public AccountResponse getAccount(Long accountId) {
        Account account = accountRepository.findById(accountId).orElseThrow(
                ()-> new TransferException(
                        ErrorCode.ACCOUNT_NOT_FOUND,
                        "Account with id " + accountId + " not found."
                )
        );

        List<AccountBalance> accountBalances = accountBalanceRepository.findAllById_AccountId(accountId);

        return AccountMapper.toAccountResponse(account, accountBalances);
    }

    public List<TransactionResponse> getTransactions(Long accountId) {

        if(!accountRepository.existsById(accountId)) {
            throw new TransferException(
                    ErrorCode.ACCOUNT_NOT_FOUND, "Account with id " + accountId + " not found.");
        }

        return transactionRepository.findBySenderAccountIdOrReceiverAccountIdOrderByCreatedAtDesc(accountId, accountId)
                .stream()
                .map(TransactionMapper::toTransactionResponse)
                .toList();
    }
}
