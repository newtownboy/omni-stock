package com.omnistock.externalorder.domain;

public class InvalidExternalOrderException extends IllegalArgumentException {

    public InvalidExternalOrderException(String message) {
        super(message);
    }
}
