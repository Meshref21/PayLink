package com.paylink.biller.electroco;

import com.paylink.ConfigService;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class ElectroCoRestClientConfig {

        @Bean("electroCoRestClient")
        RestClient electroCoRestClient(
                        RestClient.Builder builder,
                        ConfigService configService,
                        @Value("${paylink.billers.electroco.base-url:http://mock-billers:8081}") String baseUrl) {
                Duration timeout = Duration.ofSeconds(configService.getInt("biller.timeout_seconds"));
                HttpClient httpClient = HttpClient.newBuilder()
                                .connectTimeout(timeout)
                                .build();
                JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
                factory.setReadTimeout(timeout);

                return builder.clone()
                                .baseUrl(baseUrl)
                                .requestFactory(factory)
                                .build();
        }
}
