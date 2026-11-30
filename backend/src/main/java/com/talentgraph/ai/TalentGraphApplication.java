package com.talentgraph.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TalentGraphApplication {
    public static void main(String[] args) {
        SpringApplication.run(TalentGraphApplication.class, args);
    }
}
