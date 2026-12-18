package com.paylink.support.dto;

import com.paylink.account.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Response payload after blocking or unblocking an account. */
@Schema(description = "Updated customer or agent account status")
public record AccountStatusResponse(
    @Schema(
            description = "Target user UUID",
            example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID accountId,
    @Schema(description = "New account status", example = "BLOCKED") AccountStatus status) {}
