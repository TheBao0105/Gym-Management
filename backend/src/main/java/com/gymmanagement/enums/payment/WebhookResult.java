package com.gymmanagement.enums.payment;

public enum WebhookResult {
    PROCESSED,
    DUPLICATE,
    IGNORED,
    UNAUTHORIZED,
    REPLAY_REJECTED,
    PAYMENT_NOT_FOUND,
    AMOUNT_MISMATCH,
    ACCOUNT_MISMATCH,
    INVALID_STATE,
    REVIEW_REQUIRED,
    ERROR
}
