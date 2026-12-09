package com.paylink.payment;

import com.paylink.biller.topupnet.dto.TopUpNetCallbackRequest;
import com.paylink.biller.topupnet.dto.TopUpNetCallbackResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public webhook endpoint receiving asynchronous top-up results from TopUpNet (FR-14). */
@RestController
@RequestMapping("/api/callbacks")
public class TopUpNetCallbackController {

  private final PaymentOrchestrator orchestrator;

  /** Creates the TopUpNet callback controller backed by {@link PaymentOrchestrator}. */
  public TopUpNetCallbackController(PaymentOrchestrator orchestrator) {
    this.orchestrator = orchestrator;
  }

  /** Receives TopUpNet async completion or failure callbacks idempotently. */
  @PostMapping("/topupnet")
  @Operation(summary = "Handle asynchronous TopUpNet payment callback")
  public ResponseEntity<TopUpNetCallbackResponse> handleTopUpNetCallback(
      @Valid @RequestBody TopUpNetCallbackRequest request) {
    return ResponseEntity.ok(orchestrator.handleTopUpNetCallback(request));
  }
}
