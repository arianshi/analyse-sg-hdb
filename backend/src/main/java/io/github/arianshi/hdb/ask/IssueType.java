package io.github.arianshi.hdb.ask;

/** Why a sentence failed verification. */
public enum IssueType {
    /** The sentence cites no fact. */
    NO_CITATION,
    /** The sentence cites a fact that does not exist. */
    UNKNOWN_FACT,
    /** A number in the sentence matches no value of the facts it cites. */
    NUMBER_MISMATCH,
    /** A percentage's sign, or the word "rose" or "fell", disagrees with the fact. */
    DIRECTION_MISMATCH,
    /** A town is named that the cited facts do not cover. */
    TOWN_NOT_IN_FACTS,
    /** A year or month is outside the period the cited facts cover. */
    YEAR_OUT_OF_RANGE
}
