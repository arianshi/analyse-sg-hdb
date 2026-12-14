package io.github.arianshi.hdb.web;

/** A request parameter that cannot be used. The message says which one and why, and is shown to the caller. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
