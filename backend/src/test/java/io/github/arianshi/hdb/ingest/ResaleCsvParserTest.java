package io.github.arianshi.hdb.ingest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class ResaleCsvParserTest {

    private static final String HEADER =
            "month,town,flat_type,block,street_name,storey_range,floor_area_sqm,flat_model,lease_commence_date,remaining_lease,resale_price";

    /** The real first row of the dataset. */
    private static final String SAMPLE =
            "2017-01,ANG MO KIO,2 ROOM,406,ANG MO KIO AVE 10,10 TO 12,44,Improved,1979,61 years 04 months,232000";

    /** An invented second row, only here to tell rows apart. */
    private static final String OTHER =
            "2017-02,BISHAN,4 ROOM,100,BISHAN ST 11,01 TO 03,90,Model A,1985,67 years 01 months,450000";

    private static byte[] gzip(String text) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(text.getBytes(UTF_8));
        }
        return bytes.toByteArray();
    }

    private static List<RawRow> parse(String csv) {
        return ResaleCsvParser.parse(csv.getBytes(UTF_8));
    }

    @Test
    void parsesGzipAndPlain() throws IOException {
        String csv = HEADER + "\n" + SAMPLE + "\n" + OTHER + "\n";

        List<RawRow> plain = ResaleCsvParser.parse(csv.getBytes(UTF_8));
        List<RawRow> zipped = ResaleCsvParser.parse(gzip(csv));

        assertThat(plain).hasSize(2);
        assertThat(plain.get(0).fields())
                .containsEntry("month", "2017-01")
                .containsEntry("town", "ANG MO KIO")
                .containsEntry("flat_model", "Improved")
                .containsEntry("remaining_lease", "61 years 04 months")
                .containsEntry("resale_price", "232000");
        assertThat(plain.get(1).fields()).containsEntry("town", "BISHAN");
        assertThat(zipped).isEqualTo(plain);
    }

    @Test
    void missingColumnIsSchemaError() {
        String withoutPrice = HEADER.replace(",resale_price", "") + "\n" + SAMPLE.replace(",232000", "") + "\n";

        assertThatThrownBy(() -> parse(withoutPrice))
                .isInstanceOfSatisfying(DataSourceException.class, e -> {
                    assertThat(e.code()).isEqualTo(Code.SCHEMA);
                    assertThat(e.getMessage()).contains("resale_price");
                });
    }

    @Test
    void emptyPayloadIsSchemaError() {
        assertThatThrownBy(() -> ResaleCsvParser.parse(new byte[0]))
                .isInstanceOfSatisfying(DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));
    }

    @Test
    void textThatIsNotTheDatasetIsSchemaError() {
        assertThatThrownBy(() -> parse("garbage"))
                .isInstanceOfSatisfying(DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));
    }

    @Test
    void corruptGzipIsSchemaError() throws IOException {
        byte[] good = gzip(HEADER + "\n" + SAMPLE + "\n");
        byte[] truncated = Arrays.copyOf(good, good.length - 12);
        byte[] notReallyGzip = {0x1f, (byte) 0x8b, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};

        assertThatThrownBy(() -> ResaleCsvParser.parse(truncated))
                .isInstanceOfSatisfying(DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));
        assertThatThrownBy(() -> ResaleCsvParser.parse(notReallyGzip))
                .isInstanceOfSatisfying(DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));
    }

    @Test
    void equalValuesShareOneInstance() {
        // The real file has 247k rows of 11 values; one string per cell took about 280 MB of heap (an
        // OutOfMemoryError with a 256 MB heap), one per distinct value takes a fraction of that.
        List<RawRow> rows = parse(HEADER + "\n" + SAMPLE + "\n" + SAMPLE + "\n");

        assertThat(rows).hasSize(2);
        for (String column : ResaleCsvParser.COLUMNS) {
            assertThat(rows.get(1).fields().get(column)).as(column).isSameAs(rows.get(0).fields().get(column));
        }
    }

    @Test
    void headerOnlyPayloadHasNoRows() {
        assertThat(parse(HEADER + "\n")).isEmpty();
    }

    @Test
    void readsColumnsByNameKeepsValuesRawAndDropsExtraColumns() {
        // reordered columns, an unknown extra column, and padding that the cleaner must still see
        String csv = "resale_price,extra,month,town,flat_type,block,street_name,storey_range,floor_area_sqm,flat_model,"
                + "lease_commence_date,remaining_lease\n"
                + "232000,ignored, 2017-01 , ang  mo kio ,2 ROOM,406,ANG MO KIO AVE 10,10 TO 12,44,Improved,1979,61 years 04 months\n";

        List<RawRow> rows = parse(csv);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).fields().keySet())
                .containsExactlyInAnyOrder(
                        "month", "town", "flat_type", "block", "street_name", "storey_range", "floor_area_sqm",
                        "flat_model", "lease_commence_date", "remaining_lease", "resale_price");
        assertThat(rows.get(0).fields())
                .containsEntry("resale_price", "232000")
                .containsEntry("month", " 2017-01 ")
                .containsEntry("town", " ang  mo kio ")
                .containsEntry("remaining_lease", "61 years 04 months");
    }

    @Test
    void reportsPhysicalLineNumbersStartingWithTheHeaderAsLineOne() {
        // a blank line is skipped but still counts as a line; the last row has no trailing newline
        List<RawRow> rows = parse(HEADER + "\n" + SAMPLE + "\n\n" + OTHER);

        assertThat(rows).extracting(RawRow::line).containsExactly(2L, 4L);
        assertThat(rows.get(1).fields()).containsEntry("town", "BISHAN");
    }

    @Test
    void rowShorterThanTheHeaderGetsBlankFields() {
        List<RawRow> rows = parse(HEADER + "\n2017-01,ANG MO KIO,2 ROOM\n");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).fields())
                .hasSize(11)
                .containsEntry("flat_type", "2 ROOM")
                .containsEntry("resale_price", "")
                .containsEntry("remaining_lease", "");
    }
}
