package io.github.arianshi.hdb.ingest;

/**
 * A real past download of the dataset, kept so the application works without the network.
 *
 * @param bytes the gzip-compressed CSV, exactly as {@link Manifest#sha256()} and {@link Manifest#bytes()} describe it
 * @param manifest what the file is and when it was downloaded
 */
public record Snapshot(byte[] bytes, Manifest manifest) {}
