package com.paylink.mockbillers;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "mock-billers.slow-delay-ms=20",
        "mock-billers.timeout-delay-ms=30"
})
class MockBillersApplicationTests {
    @Test
    void contextLoads() {
    }
}
