package com.jinningxian.ledger.exception;

import com.jinningxian.ledger.dto.ErrorResponse;
import com.jinningxian.ledger.enums.ErrorCode;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(TransferException.class)
    public ResponseEntity<ErrorResponse> handleTransferException(TransferException e) {
        ErrorResponse response = new ErrorResponse();
        response.setMessage(e.getMessage());
        response.setErrorCode(e.getErrorCode());
        response.setTimestamp(LocalDateTime.now());

        return ResponseEntity.status(mappingHttpStatus(e.getErrorCode()))
                .body(response);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponse> handleDataAccessException(DataAccessException e) {

        ErrorResponse response = new ErrorResponse();

        response.setMessage("Data operation failed");
        response.setErrorCode(ErrorCode.DATABASE_ERROR);
        response.setTimestamp(LocalDateTime.now());

        return ResponseEntity.status(mappingHttpStatus(ErrorCode.DATABASE_ERROR))
                .body(response);
    }

    private HttpStatus mappingHttpStatus(ErrorCode errorCode) {
        return switch(errorCode) {
            case ACCOUNT_NOT_FOUND,
                 SENDER_ACCOUNT_NOT_FOUND,
                 RECEIVER_ACCOUNT_NOT_FOUND,
                 TRANSACTION_NOT_FOUND,
                 CURRENCY_BALANCE_NOT_FOUND
                    -> HttpStatus.NOT_FOUND;

            case INSUFFICIENT_FUNDS,
                 INVALID_TRANSACTION_STATUS,
                 DUPLICATE_TRANSACTION,
                 TRANSACTION_ALREADY_COMPLETED,
                 INVALID_HELD_BALANCE_STATUS,
                 RETRY_NOT_ALLOWED,
                 MAX_RETRY_EXCEEDED,
                 CONCURRENT_UPDATE,
                 TRANSACTION_ALREADY_REVERSED,
                 REVERSAL_NOT_ALLOWED
                    ->  HttpStatus.CONFLICT;

            case DATABASE_ERROR,
                 INTERNAL_SERVER_ERROR,
                 HELD_BALANCE_NOT_FOUND,
                 TRANSACTION_FAILED,
                 INVALID_EXCHANGE_RATE
                    ->  HttpStatus.INTERNAL_SERVER_ERROR;

            case EXCHANGE_RATE_UNAVAILABLE
                    ->  HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.BAD_REQUEST;
        };
    }
}
