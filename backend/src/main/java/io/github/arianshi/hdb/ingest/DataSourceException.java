package io.github.arianshi.hdb.ingest;

/** The dataset could not be obtained or is not usable. {@link #code()} says why. */
public class DataSourceException extends RuntimeException {

    /** Why the dataset is not available. */
    public enum Code {
        /** The source could not be reached or answered with a server error. */
        UNAVAILABLE(true),
        /** The source asked us to slow down. */
        RATE_LIMITED(true),
        /** The source did not answer in time. */
        TIMEOUT(true),
        /** The source has no such dataset. */
        NOT_FOUND(false),
        /** The payload is not the expected CSV: empty, corrupt, or missing columns. */
        SCHEMA(false);

        private final boolean retryable;

        Code(boolean retryable) {
            this.retryable = retryable;
        }

        /** Whether trying again later may succeed. */
        public boolean retryable() {
            return retryable;
        }
    }

    private final Code code;

    public DataSourceException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public DataSourceException(Code code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public Code code() {
        return code;
    }

    /** Whether trying again later may succeed; see {@link Code#retryable()}. */
    public boolean retryable() {
        return code.retryable();
    }
}
