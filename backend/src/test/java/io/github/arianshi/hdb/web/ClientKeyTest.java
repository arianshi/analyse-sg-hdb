package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientKeyTest {

    @Test
    void lastForwardedEntryWins() {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.addHeader("X-Forwarded-For", "9.9.9.9, 203.0.113.7");
        r.setRemoteAddr("10.0.0.1");

        assertThat(ClientKey.of(r)).isEqualTo("203.0.113.7");
    }

    @Test
    void spoofedEarlierEntriesDoNotChangeTheKey() {
        MockHttpServletRequest a = new MockHttpServletRequest();
        a.addHeader("X-Forwarded-For", "1.1.1.1, 203.0.113.7");
        MockHttpServletRequest b = new MockHttpServletRequest();
        b.addHeader("X-Forwarded-For", "2.2.2.2, 203.0.113.7");

        assertThat(ClientKey.of(a)).isEqualTo(ClientKey.of(b));
    }

    @Test
    void noHeaderUsesTheRemoteAddress() {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.setRemoteAddr("10.0.0.9");

        assertThat(ClientKey.of(r)).isEqualTo("10.0.0.9");
    }

    @Test
    void blankHeaderUsesTheRemoteAddress() {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.addHeader("X-Forwarded-For", "  ");
        r.setRemoteAddr("10.0.0.9");

        assertThat(ClientKey.of(r)).isEqualTo("10.0.0.9");
    }
}
