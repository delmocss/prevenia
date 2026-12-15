package com.prevenia;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PrevenIaApplication {

    public static void main(String[] args) {
        SpringApplication.run(PrevenIaApplication.class, args);
    }
}
