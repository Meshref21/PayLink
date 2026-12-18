package com.paylink.biller.topupnet.dto;

import com.paylink.payment.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Acknowledgement returned by PayLink's TopUpNet callback endpoint. */
@Schema(description = "TopUpNet callback processing acknowledgement")
public record TopUpNetCallbackResponse(
    @Schema(
            description = "Processing outcome",
            allowableValues = {"PROCESSED", "DUPLICATE_IGNORED"},
            example = "PROCESSED")
        String result,
    @Schema(
            description = "Payment referenceCode",
            example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        String referenceId,
    @Schema(description = "Resulting payment lifecycle state", example = "COMPLETED")
        PaymentStatus paymentStatus) {}
