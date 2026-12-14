package io.github.arianshi.hdb.ingest;

/**
 * A payload fetched from Data.gov.sg.
 *
 * @param bytes the file exactly as downloaded
 * @param url the stable poll-download URL it was requested through. The signed file URL that poll-download hands out
 *     expires within minutes and carries a signature, so it is neither kept nor cited.
 */
public record Download(byte[] bytes, String url) {}
