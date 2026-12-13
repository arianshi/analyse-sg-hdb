package io.github.arianshi.hdb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class HdbApplication {

    public static void main(String[] args) {
        SpringApplication.run(HdbApplication.class, args);
    }
}
