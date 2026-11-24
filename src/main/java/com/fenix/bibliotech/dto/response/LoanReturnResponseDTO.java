package com.fenix.bibliotech.dto.response;

import lombok.Builder;

import java.time.LocalDate;
import java.util.UUID;

@Builder(toBuilder = true)
public record LoanReturnResponseDTO(
    UUID id,
    String bookTitle,
    String customerName,
    LocalDate loanDate,
    LocalDate dueDate,
    LocalDate returnDate
) {

    public LoanReturnResponseDTO withCustomerName(String name) {
        return this.toBuilder()
                .customerName(name)
                .build();
    }
}
