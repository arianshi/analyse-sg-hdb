package io.github.arianshi.hdb.support;

import io.github.arianshi.hdb.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** The whole application on the test dataset, with MockMvc for the HTTP layer. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestDataConfig.class)
public abstract class AbstractAppTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected AppProperties props;
}
