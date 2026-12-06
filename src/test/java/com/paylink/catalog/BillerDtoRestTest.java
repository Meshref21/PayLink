package com.paylink.catalog;

import static org.assertj.core.api.Assertions.assertThat;


import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.CreateBillerRequest;
import com.paylink.catalog.dto.CreateServiceRequest;
import com.paylink.catalog.dto.InputFieldRequest;
import com.paylink.catalog.dto.InputFieldResponse;
import com.paylink.catalog.dto.ServiceResponse;
import com.paylink.catalog.dto.UpdateBillerRequest;
import com.paylink.catalog.dto.UpdateServiceRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Real HTTP REST tests for all catalog DTOs using {@link TestRestTemplate}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestPropertySource(
    properties = {
      "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "staff.admin-phone=01888888881",
      "staff.admin-password=Admin-rest-password-123"
    })
class BillerDtoRestTest {

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired private TestRestTemplate rest;

  private String adminToken;
  private String customerToken;

  @BeforeEach
  void setUp() {
    rest.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
    adminToken = login("01888888881", "Admin-rest-password-123");

    String customerPhone = "015" + UUID.randomUUID().toString().replaceAll("\\D", "").substring(0, 8);
    rest.postForEntity(
        "/auth/register",
        new RegisterRequest(
            "REST Customer", customerPhone, customerPhone + "@paylink.test", "Cust-pass-123!"),
        Void.class);
    customerToken = login(customerPhone, "Cust-pass-123!");
  }

  @Test
  void catalogDtoRoundTripOverRealHttp() {
    String code = "REST" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

    // 1. CreateBillerRequest -> BillerResponse (201)
    ResponseEntity<BillerResponse> createdBiller =
        rest.exchange(
            "/api/admin/billers",
            HttpMethod.POST,
            new HttpEntity<>(new CreateBillerRequest("RestCo", code), bearer(adminToken)),
            BillerResponse.class);
    assertThat(createdBiller.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    BillerResponse biller = createdBiller.getBody();
    assertThat(biller).isNotNull();
    assertThat(biller.code()).isEqualTo(code);
    assertThat(biller.active()).isTrue();

    // 2. UpdateBillerRequest -> BillerResponse (200)
    ResponseEntity<BillerResponse> updatedBiller =
        rest.exchange(
            "/api/admin/billers/" + biller.id(),
            HttpMethod.PUT,
            new HttpEntity<>(new UpdateBillerRequest("RestCo Updated"), bearer(adminToken)),
            BillerResponse.class);
    assertThat(updatedBiller.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(updatedBiller.getBody().name()).isEqualTo("RestCo Updated");

    // 3. CreateServiceRequest -> ServiceResponse (201)
    ResponseEntity<ServiceResponse> createdService =
        rest.exchange(
            "/api/admin/billers/" + biller.id() + "/services",
            HttpMethod.POST,
            new HttpEntity<>(
                new CreateServiceRequest(
                    "GAS", new BigDecimal("5.00"), new BigDecimal("1500.00")),
                bearer(adminToken)),
            ServiceResponse.class);
    assertThat(createdService.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    ServiceResponse svc = createdService.getBody();
    assertThat(svc).isNotNull();
    assertThat(svc.minAmount()).isEqualByComparingTo("5.00");
    assertThat(svc.maxAmount()).isEqualByComparingTo("1500.00");

    // 4. UpdateServiceRequest -> ServiceResponse (200)
    ResponseEntity<ServiceResponse> updatedService =
        rest.exchange(
            "/api/admin/services/" + svc.id(),
            HttpMethod.PUT,
            new HttpEntity<>(
                new UpdateServiceRequest(
                    "GAS_HOME", new BigDecimal("10.00"), new BigDecimal("2000.00")),
                bearer(adminToken)),
            ServiceResponse.class);
    assertThat(updatedService.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(updatedService.getBody().type()).isEqualTo("GAS_HOME");

    // 5. InputFieldRequest list -> InputFieldResponse list (200)
    ResponseEntity<List<InputFieldResponse>> updatedFields =
        rest.exchange(
            "/api/admin/services/" + svc.id() + "/input-fields",
            HttpMethod.PUT,
            new HttpEntity<>(
                List.of(new InputFieldRequest("meterId", "TEXT", true, "^[0-9]{8}$")),
                bearer(adminToken)),
            new ParameterizedTypeReference<>() {});
    assertThat(updatedFields.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(updatedFields.getBody()).hasSize(1);
    assertThat(updatedFields.getBody().get(0).name()).isEqualTo("meterId");

    // 6. Customer GET /api/billers and /api/billers/{id}/services deserialize DTOs
    ResponseEntity<List<BillerResponse>> customerBillers =
        rest.exchange(
            "/api/billers",
            HttpMethod.GET,
            new HttpEntity<>(bearer(customerToken)),
            new ParameterizedTypeReference<>() {});
    assertThat(customerBillers.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(customerBillers.getBody()).anyMatch(b -> b.id().equals(biller.id()));

    ResponseEntity<List<ServiceResponse>> customerServices =
        rest.exchange(
            "/api/billers/" + biller.id() + "/services",
            HttpMethod.GET,
            new HttpEntity<>(bearer(customerToken)),
            new ParameterizedTypeReference<>() {});
    assertThat(customerServices.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(customerServices.getBody()).hasSize(1);
    assertThat(customerServices.getBody().get(0).inputFields())
        .extracting(InputFieldResponse::name)
        .containsExactly("meterId");

    // 7. PATCH disable / enable biller
    ResponseEntity<BillerResponse> disabled =
        rest.exchange(
            "/api/admin/billers/" + biller.id() + "/disable",
            HttpMethod.PATCH,
            new HttpEntity<>(bearer(adminToken)),
            BillerResponse.class);
    assertThat(disabled.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(disabled.getBody().active()).isFalse();

    ResponseEntity<BillerResponse> enabled =
        rest.exchange(
            "/api/admin/billers/" + biller.id() + "/enable",
            HttpMethod.PATCH,
            new HttpEntity<>(bearer(adminToken)),
            BillerResponse.class);
    assertThat(enabled.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(enabled.getBody().active()).isTrue();
  }

  @Test
  void dtoValidationAndErrorResponsesOverRealHttp() {
    // Blank CreateBillerRequest -> 400
    ResponseEntity<Map> blankBiller =
        rest.exchange(
            "/api/admin/billers",
            HttpMethod.POST,
            new HttpEntity<>(new CreateBillerRequest("", ""), bearer(adminToken)),
            Map.class);
    assertThat(blankBiller.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

    // Duplicate seeded code -> 409
    ResponseEntity<Map> duplicate =
        rest.exchange(
            "/api/admin/billers",
            HttpMethod.POST,
            new HttpEntity<>(new CreateBillerRequest("Dup", "ELECTROCO"), bearer(adminToken)),
            Map.class);
    assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

    // minAmount > maxAmount -> 400
    UUID electroId = UUID.fromString("10000000-0000-0000-0000-000000000001");
    ResponseEntity<Map> badRange =
        rest.exchange(
            "/api/admin/billers/" + electroId + "/services",
            HttpMethod.POST,
            new HttpEntity<>(
                new CreateServiceRequest(
                    "SOLAR", new BigDecimal("500.00"), new BigDecimal("10.00")),
                bearer(adminToken)),
            Map.class);
    assertThat(badRange.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

    // Customer calling admin endpoint -> 403
    ResponseEntity<Void> forbidden =
        rest.exchange(
            "/api/admin/billers",
            HttpMethod.POST,
            new HttpEntity<>(new CreateBillerRequest("Nope", "NOPECO"), bearer(customerToken)),
            Void.class);
    assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
  }

  private String login(String phone, String password) {
    ResponseEntity<LoginResponse> response =
        rest.postForEntity(
            "/auth/login",
            new LoginRequest(phone, password),
            LoginResponse.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).isNotNull();
    return response.getBody().token();
  }

  private static HttpHeaders bearer(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    headers.setContentType(MediaType.APPLICATION_JSON);
    return headers;
  }
}
