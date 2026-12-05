package com.paylink.mockbillers;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MockBillersApplication {
    public static void main(String[] args) {
        SpringApplication.run(MockBillersApplication.class, args);
    }
}
