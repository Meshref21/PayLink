package com.paylink.biller.electroco;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.biller.BillerAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

class ElectroCoAdapterSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean("electroCoRestClient", RestClient.class, RestClient::create)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("paylink.billers.electroco.hmac-secret=test-secret")
            .withUserConfiguration(ElectroCoAdapter.class, ElectroCoV2Adapter.class);

    @Test
    void defaultsToV1Adapter() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(BillerAdapter.class);
            assertThat(context.getBean(BillerAdapter.class))
                    .isInstanceOf(ElectroCoAdapter.class);
        });
    }

    @Test
    void v2PropertySelectsV2Adapter() {
        runner.withPropertyValues("paylink.billers.electroco.api-version=v2")
                .run(context -> {
                    assertThat(context).hasSingleBean(BillerAdapter.class);
                    assertThat(context.getBean(BillerAdapter.class))
                            .isInstanceOf(ElectroCoV2Adapter.class);
                });
    }
}
