package io.github.arianshi.hdb.data;

import io.github.arianshi.hdb.AppProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring for the data package: the one DuckDB database, under the runtime directory. */
@Configuration(proxyBeanMethods = false)
class DataConfig {

    @Bean(destroyMethod = "close")
    DuckDbDataSource dataSource(AppProperties props) {
        return new DuckDbDataSource(props.runtimeDir().resolve("hdb.duckdb"), props.runtimeDir().resolve("duckdb-tmp"));
    }
}
