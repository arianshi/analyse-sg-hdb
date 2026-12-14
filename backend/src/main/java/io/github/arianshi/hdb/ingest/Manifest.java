package io.github.arianshi.hdb.ingest;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Describes the committed snapshot file ({@code manifest.json}, written by {@link SnapshotRefresher}).
 *
 * @param datasetId the Data.gov.sg dataset id
 * @param title the dataset's title on Data.gov.sg
 * @param url the poll-download URL the file was fetched through
 * @param retrievedAt when it was fetched
 * @param sha256 hex SHA-256 of the gzip file
 * @param bytes size of the gzip file
 * @param rows number of data rows in the CSV, before any cleaning
 * @param licence the licence of the data
 */
public record Manifest(
        String datasetId,
        String title,
        String url,
        Instant retrievedAt,
        String sha256,
        long bytes,
        int rows,
        String licence) {

    private static final JsonMapper JSON =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    /**
     * Reads a manifest from its JSON text.
     *
     * @throws tools.jackson.core.JacksonException when the text is not a manifest
     */
    public static Manifest fromJson(byte[] json) {
        return JSON.readValue(json, Manifest.class);
    }

    /** The manifest as indented JSON ending in a newline, so the committed file diffs and reads well. */
    public byte[] toJson() {
        return (JSON.writeValueAsString(this) + "\n").getBytes(UTF_8);
    }

    /** Lower-case hex SHA-256 of {@code bytes}. */
    public static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java runtime has SHA-256", e);
        }
    }
}
