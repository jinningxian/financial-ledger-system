package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.TransactionResponse;
import com.jinningxian.ledger.entity.Transaction;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.enums.TransactionStatus;
import com.jinningxian.ledger.enums.TransactionType;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.mapper.TransactionMapper;
import com.jinningxian.ledger.repository.TransactionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransactionReversalService {

    private final TransactionRepository transactionRepository;
    private final TransactionExecutionService transactionExecutionService;

    public TransactionReversalService(TransactionRepository transactionRepository, TransactionExecutionService transactionExecutionService) {
        this.transactionRepository = transactionRepository;
        this.transactionExecutionService = transactionExecutionService;
    }

    public TransactionResponse reverse(UUID originalEventId, UUID idempotencyKey) {
        if(originalEventId == null || idempotencyKey == null) {
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Original event ID and idempotency key are required"
            );
        }

        Optional<Transaction> existingTransaction = transactionRepository.findByIdempotencyKey(idempotencyKey);

        if(existingTransaction.isPresent()) {
            Transaction existing = existingTransaction.get();
            validateIdempotencyPayload(existing, originalEventId);
            return TransactionMapper.toTransactionResponse(existing);
        }

        Transaction originalTransaction = transactionRepository.findById(originalEventId).orElseThrow(() ->
                new TransferException(ErrorCode.TRANSACTION_NOT_FOUND, "Original transaction not found"));

        validateOriginalTransaction(originalTransaction);

        Optional<Transaction> existingReversal = transactionRepository.findByOriginalEventId(originalEventId);

        if(existingReversal.isPresent()) {
            return handleExistingReversal(existingReversal.get(), idempotencyKey);
        }

        Transaction reversalTransaction = createReversalTransaction(originalTransaction, idempotencyKey);

        try{
            Transaction completedTransaction = transactionExecutionService.executeTransfer(reversalTransaction);
            return TransactionMapper.toTransactionResponse(completedTransaction);

        }catch (DataIntegrityViolationException ex){
            existingTransaction = transactionRepository.findByIdempotencyKey(idempotencyKey);

            if(existingTransaction.isPresent()) {
                Transaction existing = existingTransaction.get();
                validateIdempotencyPayload(existing, originalEventId);
                return TransactionMapper.toTransactionResponse(existing);
            }

            existingReversal = transactionRepository.findByOriginalEventId(originalEventId);

            if(existingReversal.isPresent()) {
                return handleExistingReversal(existingReversal.get(), idempotencyKey);
            }

            throw ex;
        }
    }

    private void validateOriginalTransaction(Transaction transaction) {
        if(transaction.getTransactionType() != TransactionType.TRANSFER) {
            throw new TransferException(
                    ErrorCode.REVERSAL_NOT_ALLOWED,
                    "Only transfer transactions are supported"
            );
        }

        if(transaction.getStatus() != TransactionStatus.COMPLETED) {
            throw new TransferException(
                    ErrorCode.INVALID_TRANSACTION_STATUS,
                    "Only completed transactions are supported"
            );
        }
    }

    private void validateIdempotencyPayload(Transaction transaction, UUID originalEventId) {
        boolean samePayload = transaction.getTransactionType() == TransactionType.REVERSAL
                && originalEventId.equals(transaction.getOriginalEventId());

        if(!samePayload) {
            throw new TransferException(
                    ErrorCode.DUPLICATE_TRANSACTION,
                    "Idempotency payloads has been used with different request"
            );
        }
    }

    private TransactionResponse handleExistingReversal(Transaction reversal, UUID idempotencyKey) {
        if(idempotencyKey.equals(reversal.getIdempotencyKey())) {
            return TransactionMapper.toTransactionResponse(reversal);
        }
        throw new TransferException(
                ErrorCode.TRANSACTION_ALREADY_REVERSED,
                "Original transaction has already been reversed"
        );

    }

    private Transaction createReversalTransaction(Transaction original, UUID idempotencyKey) {
        Transaction reversal = new Transaction();
        reversal.setEventId(UUID.randomUUID());
        reversal.setIdempotencyKey(idempotencyKey);

        reversal.setTransactionType(TransactionType.REVERSAL);
        reversal.setOriginalEventId(original.getEventId());

        reversal.setSenderAccountId(original.getReceiverAccountId());
        reversal.setReceiverAccountId(original.getSenderAccountId());

        reversal.setSourceAmount(original.getDestinationAmount());
        reversal.setDestinationAmount(original.getSourceAmount());

        reversal.setSourceCurrencyCode(original.getDestinationCurrencyCode());
        reversal.setDestinationCurrencyCode(original.getSourceCurrencyCode());

        BigDecimal reversalExchangeRate = reversal.getDestinationAmount().divide(reversal.getSourceAmount(), 12, RoundingMode.HALF_EVEN);

        if(reversalExchangeRate.compareTo(BigDecimal.ZERO) <= 0 || reversalExchangeRate.precision() > 28) {
            throw new TransferException(
                    ErrorCode.INVALID_EXCHANGE_RATE,
                    "Reversal exchange rate exceeds supported precision"
            );
        }
        reversal.setExchangeRate(reversalExchangeRate);

        reversal.setStatus(TransactionStatus.PENDING);
        reversal.setRetryCount(0);
        reversal.setErrorCode(null);

        return reversal;
    }




}
