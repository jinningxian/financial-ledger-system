package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.TransactionResponse;
import com.jinningxian.ledger.dto.TransferRequest;
import com.jinningxian.ledger.entity.Transaction;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.enums.TransactionStatus;
import com.jinningxian.ledger.enums.TransactionType;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.repository.AccountRepository;
import com.jinningxian.ledger.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private ExchangeRateService exchangeRateService;

    @Mock
    private TransactionExecutionService transactionExecutionService;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private TransactionService transactionService;

    @Test
    void shouldRejectSelfTransfer() {

        TransferRequest request = new TransferRequest();

        request.setSenderAccountId(2L);
        request.setReceiverAccountId(2L);
        request.setSourceAmount(new BigDecimal("100"));
        request.setSourceCurrencyCode("SGD");
        request.setDestinationCurrencyCode("SGD");

        UUID idempotencyKey = UUID.randomUUID();

        TransferException exception = assertThrows(
                TransferException.class,
                () -> transactionService.transfer(
                        request, idempotencyKey)
        );

        assertEquals(
                ErrorCode.SELF_TRANSFER_NOT_ALLOWED,
                exception.getErrorCode()
        );

        verifyNoInteractions(
                accountRepository,
                exchangeRateService,
                transactionExecutionService,
                transactionRepository
        );
    }

    @Test
    void shouldReturnExistingTransactionForSameIdempotencyKey() {

        UUID idempotencyKey = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        TransferRequest request = new TransferRequest();

        request.setSenderAccountId(2L);
        request.setReceiverAccountId(3L);
        request.setSourceAmount(new BigDecimal("100"));
        request.setSourceCurrencyCode("SGD");
        request.setDestinationCurrencyCode("SGD");

        Transaction existingTransaction = new Transaction();

        existingTransaction.setEventId(eventId);
        existingTransaction.setIdempotencyKey(idempotencyKey);
        existingTransaction.setTransactionType(TransactionType.TRANSFER);

        existingTransaction.setSenderAccountId(2L);
        existingTransaction.setReceiverAccountId(3L);

        existingTransaction.setSourceAmount(new BigDecimal("100"));
        existingTransaction.setDestinationAmount(new BigDecimal("100"));

        existingTransaction.setSourceCurrencyCode("SGD");
        existingTransaction.setDestinationCurrencyCode("SGD");

        existingTransaction.setExchangeRate(BigDecimal.ONE);
        existingTransaction.setStatus(TransactionStatus.COMPLETED);
        existingTransaction.setRetryCount(0);

        when(transactionRepository.findByIdempotencyKey(idempotencyKey))
                .thenReturn(Optional.of(existingTransaction));

        TransactionResponse response =
                transactionService.transfer(request, idempotencyKey);

        assertEquals(eventId, response.getEventId());

        assertEquals(
                TransactionStatus.COMPLETED,
                response.getStatus()
        );

        verify(transactionRepository)
                .findByIdempotencyKey(idempotencyKey);

        verifyNoInteractions(
                accountRepository,
                exchangeRateService,
                transactionExecutionService
        );
    }
}
