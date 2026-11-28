package com.jinningxian.ledger.exception;

import com.jinningxian.ledger.enums.ErrorCode;
import lombok.Getter;

@Getter
public class TransferException extends RuntimeException{
    private final ErrorCode errorCode;

    public TransferException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
