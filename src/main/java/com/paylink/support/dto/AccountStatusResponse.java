package com.paylink.support.dto;

import com.paylink.account.AccountStatus;
import java.util.UUID;

public record AccountStatusResponse(UUID accountId, AccountStatus status) {}
