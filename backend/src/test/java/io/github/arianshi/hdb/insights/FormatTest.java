package io.github.arianshi.hdb.insights;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FormatTest {

    @Test
    void sgdRounding() {
        assertThat(Format.sgd(529_500)).isEqualTo("S$530,000");
        assertThat(Format.sgd(617_500)).isEqualTo("S$618,000");
        assertThat(Format.sgd(5_295)).isEqualTo("S$5,295");
        assertThat(Format.sgd(1_254_000)).isEqualTo("S$1.25M");
    }

    @Test
    void pctAndChange() {
        assertThat(Format.pct(2.3188, true)).isEqualTo("+2.3%");
        assertThat(Format.pct(-6.8, true)).isEqualTo("-6.8%");
        assertThat(Format.change(-6.8)).isEqualTo("fell 6.8%");
        assertThat(Format.change(0.04)).isEqualTo("was unchanged");
        assertThat(Format.change(2.3)).isEqualTo("rose 2.3%");
        assertThat(Format.town("ANG MO KIO")).isEqualTo("Ang Mo Kio");
        assertThat(Format.town("KALLANG/WHAMPOA")).isEqualTo("Kallang/Whampoa");
        assertThat(Format.town("4 ROOM")).isEqualTo("4 Room");
    }
}
