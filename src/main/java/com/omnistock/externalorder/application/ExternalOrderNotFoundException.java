package com.omnistock.externalorder.application;

import java.util.NoSuchElementException;

public class ExternalOrderNotFoundException extends NoSuchElementException {

    public ExternalOrderNotFoundException(String message) {
        super(message);
    }
}
