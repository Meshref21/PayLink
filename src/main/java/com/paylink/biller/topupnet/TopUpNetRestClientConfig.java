package com.paylink.biller.topupnet;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** HTTP client configuration for TopUpNet with a 10-second connect and read timeout. */
@Configuration
public class TopUpNetRestClientConfig {

  @Bean("topUpNetRestClient")
  RestClient topUpNetRestClient(
      RestClient.Builder builder,
      @Value("${paylink.billers.topupnet.base-url:http://mock-billers:8081}") String baseUrl,
      @Value("${paylink.billers.topupnet.timeout-ms:10000}") long timeoutMs) {
    Duration timeout = Duration.ofMillis(timeoutMs);
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(timeout);

    return builder
        .clone()
        .baseUrl(baseUrl)
        .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
        .requestFactory(factory)
        .build();
  }
}
