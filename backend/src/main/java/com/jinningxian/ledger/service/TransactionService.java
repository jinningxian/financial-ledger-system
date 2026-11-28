package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.TransactionResponse;
import com.jinningxian.ledger.dto.TransferRequest;
import com.jinningxian.ledger.entity.Transaction;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.enums.TransactionStatus;
import com.jinningxian.ledger.enums.TransactionType;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.mapper.TransactionMapper;
import com.jinningxian.ledger.repository.AccountRepository;
import com.jinningxian.ledger.repository.TransactionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransactionService {

    private final AccountRepository accountRepository;
    private final ExchangeRateService exchangeRateService;
    private final TransactionExecutionService transactionExecutionService;
    private final TransactionRepository transactionRepository;

    public TransactionService(AccountRepository accountRepository, ExchangeRateService exchangeRateService,
                              TransactionExecutionService transactionExecutionService,  TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.exchangeRateService = exchangeRateService;
        this.transactionExecutionService = transactionExecutionService;
        this.transactionRepository = transactionRepository;
    }

    public TransactionResponse transfer(TransferRequest transferRequest, UUID idempotencyKey) {

        validateTransferRequest(transferRequest);

        if(idempotencyKey == null) {
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Idempotency Key is required."
            );
        }

        Optional<Transaction> existingTransaction =
                transactionRepository.findByIdempotencyKey(idempotencyKey);

        if(existingTransaction.isPresent()) {
            Transaction transaction = existingTransaction.get();

            validateIdempotencyPayload(transaction, transferRequest);

            return TransactionMapper.toTransactionResponse(transaction);
        }

        validateAccounts(transferRequest.getSenderAccountId(), transferRequest.getReceiverAccountId());

        BigDecimal exchangeRate = exchangeRateService.getExchangeRate(
                transferRequest.getSourceCurrencyCode(),
                transferRequest.getDestinationCurrencyCode()
        );

        BigDecimal destinationAmount = calculateDestinationAmount(transferRequest.getSourceAmount(), exchangeRate);

        Transaction transaction = createTransaction(transferRequest, exchangeRate, destinationAmount, idempotencyKey);

        try {
            Transaction completedTransaction = transactionExecutionService.executeTransfer(transaction);

            return TransactionMapper.toTransactionResponse(completedTransaction);
        } catch (DataIntegrityViolationException ex) {

            existingTransaction =
                    transactionRepository.findByIdempotencyKey(idempotencyKey);
            if(existingTransaction.isEmpty()) {
                throw ex;
            }

            Transaction existing= existingTransaction.get();

            validateIdempotencyPayload(existing, transferRequest);
            return TransactionMapper.toTransactionResponse(existing);
        }
    }


    private void validateTransferRequest(TransferRequest transferRequest) {
        if(transferRequest == null || transferRequest.getReceiverAccountId() == null
        || transferRequest.getSenderAccountId() == null || transferRequest.getReceiverAccountId() <= 0 || transferRequest.getSenderAccountId() <= 0) {
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Invalid Transfer Request"
            );
        }

        if(transferRequest.getSenderAccountId().equals(transferRequest.getReceiverAccountId())) {
            throw new TransferException(
                    ErrorCode.SELF_TRANSFER_NOT_ALLOWED,
                    "sender and receiver cannot be the same"
            );
        }

        BigDecimal sourceAmount = transferRequest.getSourceAmount();

        if(sourceAmount == null || sourceAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new TransferException(
                    ErrorCode.INVALID_AMOUNT,
                    "Transfer amount must be greater than zero"
            );
        }

        if(sourceAmount.scale() > 8 || sourceAmount.precision() - sourceAmount.scale() > 20) {
            throw new TransferException(
                    ErrorCode.INVALID_AMOUNT_PRECISION,
                    "Invalid transfer amount precision"
            );
        }
    }

    private void validateAccounts(
            Long senderAccountId, Long ReceiverAccountId
    ) {
        if(!accountRepository.existsById(senderAccountId)) {
            throw new TransferException(
                    ErrorCode.SENDER_ACCOUNT_NOT_FOUND,
                    "Sender account not found"
            );
        }

        if(!accountRepository.existsById(ReceiverAccountId)) {
            throw new TransferException(
                    ErrorCode.RECEIVER_ACCOUNT_NOT_FOUND,
                    "Receiver account not found"
            );
        }
    }

    private BigDecimal calculateDestinationAmount(
            BigDecimal sourceAmount,
            BigDecimal exchangeRate
    ) {
        BigDecimal destinationAmount = sourceAmount.multiply(exchangeRate).setScale(8, RoundingMode.HALF_EVEN);

        if(destinationAmount.compareTo(BigDecimal.ZERO) <= 0 || destinationAmount.precision() > 28) {
            throw new TransferException(
                    ErrorCode.INVALID_AMOUNT,
                    "Invalid destination amount"
            );
        }
        return destinationAmount;
    }

    private Transaction createTransaction(TransferRequest transferRequest,
                                          BigDecimal exchangeRate, BigDecimal destinationAmount, UUID idempotencyKey) {
        Transaction transaction = new Transaction();

        transaction.setEventId(UUID.randomUUID());

        transaction.setIdempotencyKey(idempotencyKey);

        transaction.setSenderAccountId(transferRequest.getSenderAccountId());
        transaction.setReceiverAccountId(transferRequest.getReceiverAccountId());

        transaction.setSourceAmount(transferRequest.getSourceAmount());
        transaction.setDestinationAmount(destinationAmount);
        transaction.setExchangeRate(exchangeRate);
        transaction.setSourceCurrencyCode(transferRequest.getSourceCurrencyCode());
        transaction.setDestinationCurrencyCode(transferRequest.getDestinationCurrencyCode());

        transaction.setStatus(TransactionStatus.PENDING);
        transaction.setRetryCount(0);
        transaction.setErrorCode(null);

        transaction.setTransactionType(TransactionType.TRANSFER);
        transaction.setOriginalEventId(null);

        return transaction;
    }

    private void validateIdempotencyPayload(Transaction transaction, TransferRequest transferRequest) {
        boolean samePayload = transaction.getTransactionType() == TransactionType.TRANSFER
                &&transaction.getSenderAccountId().equals(transferRequest.getSenderAccountId())
                && transaction.getReceiverAccountId().equals(transferRequest.getReceiverAccountId())
                && transaction.getSourceAmount().compareTo(transferRequest.getSourceAmount()) == 0
                && transaction.getSourceCurrencyCode().equals(transferRequest.getSourceCurrencyCode())
                && transaction.getDestinationCurrencyCode().equals(transferRequest.getDestinationCurrencyCode());

        if(!samePayload) {
            throw new TransferException(
                    ErrorCode.DUPLICATE_TRANSACTION,
                    "Idempotency key has already been used with different transfer request"
            );
        }
    }
}
