package com.paylink.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Configures the SpringDoc OpenAPI 3 specification and Swagger UI metadata for PayLink. */
@Configuration
public class OpenApiConfig {

  public static final String BEARER_AUTH = "bearerAuth";

  /** Defines the PayLink OpenAPI specification metadata, module tags, servers, and JWT scheme. */
  @Bean
  public OpenAPI payLinkOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("PayLink API")
                .version("1.0.0")
                .description(
                    "PayLink bill-payment and wallet backend (EGP). "
                        + "Supports customer and agent registration, JWT authentication, "
                        + "ledger-backed EGP wallets, biller catalog management, bill inquiries, "
                        + "idempotent bill payments with hold/capture semantics, asynchronous "
                        + "TopUpNet callbacks, refund requests, support operations, and "
                        + "settlement reconciliation.")
                .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")))
        .servers(List.of(new Server().url("/").description("PayLink API server")))
        .tags(
            List.of(
                new Tag()
                    .name("Accounts and Wallet")
                    .description(
                        "Registration, login, wallet balance, top-ups, and account status"),
                new Tag()
                    .name("Biller Catalog")
                    .description("Active biller discovery and admin catalog management"),
                new Tag()
                    .name("Payments")
                    .description(
                        "Bill inquiries, idempotent bill payments, retries, refunds, and history"),
                new Tag()
                    .name("Biller Integration")
                    .description("External biller webhook callbacks (TopUpNet)"),
                new Tag()
                    .name("Fees")
                    .description("Service fee rules (fixed, percentage, tiered, and promotions)"),
                new Tag()
                    .name("Notifications")
                    .description("Asynchronous payment status notifications and outbox delivery"),
                new Tag()
                    .name("Fraud")
                    .description(
                        "Pre-payment checks: blocked accounts, payment limits, daily limits, "
                            + "and velocity"),
                new Tag()
                    .name("Reconciliation")
                    .description("Settlement CSV upload and discrepancy reporting")))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER_AUTH,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("JWT issued by POST /auth/login")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
  }
}
