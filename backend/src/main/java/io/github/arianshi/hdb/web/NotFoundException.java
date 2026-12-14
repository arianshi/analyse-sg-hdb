package io.github.arianshi.hdb.web;

/** Something the caller asked for does not exist. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
