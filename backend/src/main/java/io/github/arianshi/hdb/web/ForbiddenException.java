package io.github.arianshi.hdb.web;

/** A request that is well formed but not allowed, such as a refresh with the wrong key. */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
