package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.data.DataService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Fetches the dataset again from Data.gov.sg. Disabled unless {@code app.refresh-api-key} is set. */
@RestController
@RequestMapping("/api/admin")
@Profile("!refresh-snapshot")
public class AdminController {

    static final String KEY_HEADER = "X-API-Key";

    private final DataService data;
    private final AppProperties props;

    public AdminController(DataService data, AppProperties props) {
        this.data = data;
        this.props = props;
    }

    @PostMapping("/refresh")
    public MetaResponse refresh(@RequestHeader(value = KEY_HEADER, required = false) String key) {
        String expected = props.refreshApiKey();
        if (expected == null || expected.isBlank()) {
            throw new ForbiddenException("refresh is disabled: no API key is configured");
        }
        if (key == null || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8))) {
            throw new ForbiddenException("refresh needs the " + KEY_HEADER + " header with the right key");
        }
        return MetaResponse.of(data.reload());
    }
}
