package com.jinningxian.ledger.controller;

import com.jinningxian.ledger.dto.TransactionResponse;
import com.jinningxian.ledger.dto.TransferRequest;
import com.jinningxian.ledger.service.TransactionReversalService;
import com.jinningxian.ledger.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/transactions")
public class TransactionController {

    private final TransactionService transactionService;
    private final TransactionReversalService transactionReversalService;

    public TransactionController(TransactionService transactionService,
                                 TransactionReversalService transactionReversalService) {
        this.transactionService = transactionService;
        this.transactionReversalService = transactionReversalService;
    }

    @PostMapping
    public ResponseEntity<TransactionResponse> transfer(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody TransferRequest transferRequest) {

        TransactionResponse transactionResponse
                = transactionService.transfer(transferRequest, idempotencyKey);

        return ResponseEntity.status(HttpStatus.CREATED).body(transactionResponse);
    }

    @PostMapping("/{eventId}/reversal")
    public ResponseEntity<TransactionResponse> reverse(
            @PathVariable("eventId") UUID originalEventId,
            @RequestHeader("Idempotency-key") UUID idempotencyKey
    ) {
        TransactionResponse transactionResponse
                = transactionReversalService.reverse(originalEventId, idempotencyKey);

        return ResponseEntity.status(HttpStatus.CREATED).body(transactionResponse);
    }
}
