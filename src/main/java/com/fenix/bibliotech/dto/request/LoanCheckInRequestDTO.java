package com.fenix.bibliotech.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

@Builder
public record LoanCheckInRequestDTO(
        @NotBlank(message = "{customer.identification.required}")
        String customerName
) {
}
