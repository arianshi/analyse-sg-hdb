package io.github.arianshi.hdb.ask;

/** Works out what a question asks. */
public interface IntentParser {

    Intent parse(String question);
}
