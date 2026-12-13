package io.github.arianshi.hdb.ingest;

/** A kind of finding in the data-quality report; {@link ResaleCleaner} says when each one is raised. */
public enum DqCode {
    /** The row repeats an earlier row; dropped. */
    DUPLICATE_ROW(true),
    /** The price is not a number above 0 and up to 5,000,000 dollars; dropped. */
    INVALID_PRICE(true),
    /** The floor area is not a number from 20 to 400 sqm; dropped. */
    INVALID_AREA(true),
    /** The month is not {@code yyyy-MM} between 2017-01 and the latest allowed month; dropped. */
    INVALID_MONTH(true),
    /** The storey range is not {@code NN TO NN} with the first number not above the second; dropped. */
    INVALID_STOREY(true),
    /** The lease commence year is not a year from 1960 to the latest allowed year; dropped. */
    INVALID_LEASE(true),
    /** The remaining lease is blank or unreadable; the row is kept with no value. */
    MISSING_REMAINING_LEASE(false),
    /** A label had stray leading, trailing or repeated whitespace that was normalised; the row is kept. */
    LABEL_VARIANT(false);

    private final boolean dropsRow;

    DqCode(boolean dropsRow) {
        this.dropsRow = dropsRow;
    }

    /** Whether a row counted under this code is removed from the data (as opposed to kept with a note). */
    public boolean dropsRow() {
        return dropsRow;
    }
}
