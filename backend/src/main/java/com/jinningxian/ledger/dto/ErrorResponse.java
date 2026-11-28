package com.jinningxian.ledger.dto;

import com.jinningxian.ledger.enums.ErrorCode;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ErrorResponse {
    private ErrorCode errorCode;
    private String message;
    private LocalDateTime timestamp;
}
