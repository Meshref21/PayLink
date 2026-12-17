package com.paylink.support.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SupportActionRequest(@NotBlank @Size(max = 255) String reason) {}
