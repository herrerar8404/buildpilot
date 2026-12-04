package com.acdiorr.buildpilot.exception;

/** Invalid quotation scope or calculated amount supplied by the caller. */
public class QuotationValidationException extends RuntimeException {
    public QuotationValidationException(String message) {
        super(message);
    }
}
