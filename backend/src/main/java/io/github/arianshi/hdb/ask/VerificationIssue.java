package io.github.arianshi.hdb.ask;

/**
 * One problem found in a draft.
 *
 * @param claim the index of the sentence, from 0
 * @param type what is wrong
 * @param detail a sentence for people, saying what was found
 */
public record VerificationIssue(int claim, IssueType type, String detail) {}
