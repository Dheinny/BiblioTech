package com.fenix.bibliotech.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

import java.util.UUID;

@Builder
public record LoanReturnRequestDTO(
        @NotBlank(message = "{customer.identification.required}")
        String customerName
) {
}
