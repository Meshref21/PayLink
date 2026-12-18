package com.paylink.payment;

import com.paylink.biller.topupnet.dto.TopUpNetCallbackRequest;
import com.paylink.biller.topupnet.dto.TopUpNetCallbackResponse;
import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public webhook endpoint receiving asynchronous top-up results from TopUpNet (FR-14). */
@RestController
@RequestMapping("/api/callbacks")
@Tag(name = "Biller Integration")
public class TopUpNetCallbackController {

  private final PaymentOrchestrator orchestrator;

  /** Creates the TopUpNet callback controller backed by {@link PaymentOrchestrator}. */
  public TopUpNetCallbackController(PaymentOrchestrator orchestrator) {
    this.orchestrator = orchestrator;
  }

  /** Receives TopUpNet async completion or failure callbacks idempotently. */
  @PostMapping("/topupnet")
  @SecurityRequirements
  @Operation(
      summary = "Handle asynchronous TopUpNet payment callback",
      description =
          "Public webhook called by TopUpNet with SUCCESS or FAILED outcome. Processed under a "
              + "pessimistic row lock: duplicate callbacks for already COMPLETED, FAILED, or "
              + "REFUNDED payments are ignored, logged, and acknowledged with HTTP 200 and "
              + "result=DUPLICATE_IGNORED.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Callback processed or duplicate ignored",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = TopUpNetCallbackResponse.class),
                examples = {
                  @ExampleObject(
                      name = "Processed callback",
                      value =
                          "{\"result\":\"PROCESSED\","
                              + "\"referenceId\":\"PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab\","
                              + "\"paymentStatus\":\"COMPLETED\"}"),
                  @ExampleObject(
                      name = "Duplicate ignored",
                      value =
                          "{\"result\":\"DUPLICATE_IGNORED\","
                              + "\"referenceId\":\"PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab\","
                              + "\"paymentStatus\":\"COMPLETED\"}")
                })),
    @ApiResponse(
        responseCode = "400",
        description = "Blank referenceId or unsupported callback status",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Payment or wallet hold not found for referenceId",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "409",
        description = "Illegal payment state transition for callback",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public ResponseEntity<TopUpNetCallbackResponse> handleTopUpNetCallback(
      @Valid @RequestBody TopUpNetCallbackRequest request) {
    return ResponseEntity.ok(orchestrator.handleTopUpNetCallback(request));
  }
}
