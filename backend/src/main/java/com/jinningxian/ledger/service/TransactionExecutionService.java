package com.jinningxian.ledger.service;

import com.jinningxian.ledger.entity.AccountBalanceId;
import com.jinningxian.ledger.entity.HeldBalance;
import com.jinningxian.ledger.entity.Transaction;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.enums.HeldBalanceStatus;
import com.jinningxian.ledger.enums.TransactionStatus;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import com.jinningxian.ledger.repository.HeldBalanceRepository;
import com.jinningxian.ledger.repository.TransactionRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@Service
public class TransactionExecutionService {

    private final AccountBalanceRepository accountBalanceRepository;
    private final TransactionRepository transactionRepository;
    private final HeldBalanceRepository heldBalanceRepository;

    public TransactionExecutionService(AccountBalanceRepository accountBalanceRepository,
                                       TransactionRepository transactionRepository,
                                       HeldBalanceRepository heldBalanceRepository) {
        this.accountBalanceRepository = accountBalanceRepository;
        this.transactionRepository = transactionRepository;
        this.heldBalanceRepository = heldBalanceRepository;
    }

    @Transactional
    public Transaction executeTransfer(Transaction transaction) {
        if(transaction.getStatus() != TransactionStatus.PENDING) {
            throw new TransferException(
                    ErrorCode.INVALID_TRANSACTION_STATUS,
                    "Initial transaction status must be PENDING"
            );
        }

        transaction.setStatus(TransactionStatus.PROCESSING);

        transaction = transactionRepository.saveAndFlush(transaction);

        accountBalanceRepository.createAccountBalanceIFNotExist(
                transaction.getReceiverAccountId(),
                transaction.getDestinationCurrencyCode()
        );

        lockBalancesInOrder(transaction);

        reserveFunds(transaction);

        completeTransfer(transaction);

        transaction.setStatus(TransactionStatus.COMPLETED);
        transaction.setErrorCode(null);

        return transactionRepository.saveAndFlush(transaction);


    }

    private void reserveFunds(Transaction transaction) {

        int updateRows = accountBalanceRepository.reserveBalance(
                transaction.getSenderAccountId(),
                transaction.getSourceCurrencyCode(),
                transaction.getSourceAmount()
        );

        if(updateRows != 1) {
            throw new TransferException(
                    ErrorCode.INSUFFICIENT_FUNDS,
                    "Insufficient available funds"
            );
        }

        HeldBalance heldBalance = new HeldBalance();

        heldBalance.setEventId(transaction.getEventId());
        heldBalance.setSenderAccountId(transaction.getSenderAccountId());
        heldBalance.setSenderCurrencyCode(transaction.getSourceCurrencyCode());
        heldBalance.setAmount(transaction.getSourceAmount());
        heldBalance.setStatus(HeldBalanceStatus.HELD);

        heldBalanceRepository.saveAndFlush(heldBalance);
    }

    private void completeTransfer(Transaction transaction) {

        HeldBalance heldBalance = heldBalanceRepository.findById(transaction.getEventId())
                .orElseThrow(() -> new TransferException(
                        ErrorCode.HELD_BALANCE_NOT_FOUND,
                        "Held balance not found"
                ));

        if(heldBalance.getStatus() != HeldBalanceStatus.HELD) {
            throw new TransferException(
                    ErrorCode.INVALID_HELD_BALANCE_STATUS,
                    "Held balance status must be HELD at this stage"
            );
        }

        if(!heldBalance.getSenderAccountId().equals(transaction.getSenderAccountId())
        || !heldBalance.getSenderCurrencyCode().equals(transaction.getSourceCurrencyCode())
        ||heldBalance.getAmount().compareTo(transaction.getSourceAmount()) != 0) {
            throw new TransferException(
                    ErrorCode.INVALID_HELD_BALANCE_STATUS,
                    "Held balance does not match transaction"
            );
        }

        int captureRows = accountBalanceRepository.captureBalance(
                transaction.getSenderAccountId(),
                transaction.getSourceCurrencyCode(),
                transaction.getSourceAmount()
        );

        if(captureRows != 1) {
            throw new TransferException(
                    ErrorCode.TRANSACTION_FAILED,
                    "Unable to capture sender balance"
            );
        }

        int creditRows = accountBalanceRepository.creditBalance(
                transaction.getReceiverAccountId(),
                transaction.getDestinationCurrencyCode(),
                transaction.getDestinationAmount()
        );

        if(creditRows != 1) {
            throw new TransferException(
                    ErrorCode.TRANSACTION_FAILED,
                    "Unable to credit receiver balance"
            );
        }

        heldBalance.setStatus(HeldBalanceStatus.CAPTURED);

        heldBalanceRepository.saveAndFlush(heldBalance);
    }

    private void lockBalancesInOrder(Transaction transaction) {

        Comparator<AccountBalanceId> balanceOrder = Comparator
                .comparing(AccountBalanceId::getAccountId)
                .thenComparing(AccountBalanceId::getCurrencyCode);

        List<AccountBalanceId> balanceIds = Stream.of(
                        new AccountBalanceId(transaction.getSenderAccountId(),
                                transaction.getSourceCurrencyCode()),
                        new AccountBalanceId(transaction.getReceiverAccountId(),
                                transaction.getDestinationCurrencyCode()
                        )).sorted(balanceOrder)
                .toList();

        for (AccountBalanceId balanceId : balanceIds) {
            boolean balanceExists = !accountBalanceRepository
                    .lockBalanceRow(balanceId.getAccountId(),
                            balanceId.getCurrencyCode()).isEmpty();

            if (!balanceExists) {
                throw new TransferException(
                        ErrorCode.CURRENCY_BALANCE_NOT_FOUND,
                        "Account currency balance not found");
            }
        }
    }

}
