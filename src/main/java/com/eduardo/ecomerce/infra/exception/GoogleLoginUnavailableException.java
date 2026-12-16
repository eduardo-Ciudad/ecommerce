package com.eduardo.ecomerce.infra.exception;

public class GoogleLoginUnavailableException extends RuntimeException {

    public GoogleLoginUnavailableException(String message) {
        super(message);
    }

    public GoogleLoginUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
