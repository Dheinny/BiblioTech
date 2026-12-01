package com.fenix.bibliotech.controller;

import com.fenix.bibliotech.domain.helper.CustomerIdentifier;
import com.fenix.bibliotech.dto.request.LoanCheckInRequestDTO;
import com.fenix.bibliotech.dto.request.LoanRequestDTO;
import com.fenix.bibliotech.dto.response.LoanCheckInResponseDTO;
import com.fenix.bibliotech.dto.response.LoanResponseDTO;
import com.fenix.bibliotech.service.LoanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/loans")
public class LoanController {

    private final LoanService loanService;

    @PostMapping
    public ResponseEntity<LoanResponseDTO> checkout (@Valid @RequestBody LoanRequestDTO loanRequest) {
        LoanResponseDTO loanResponse = loanService.checkoutBook(loanRequest);

        URI uri = ServletUriComponentsBuilder
                .fromCurrentRequestUri()
                .path("/{id}").buildAndExpand(loanResponse.id())
                .toUri();

        return ResponseEntity.created(uri).body(loanResponse);
    }

    @PatchMapping("/{id}/check-in")
    public ResponseEntity<LoanCheckInResponseDTO> checkInBook(@PathVariable("id") UUID loanId, @Valid @RequestBody LoanCheckInRequestDTO checkInRequest) {
        UUID customerId = CustomerIdentifier.generateId(checkInRequest.customerName());

        LoanCheckInResponseDTO checkInResponse = loanService.checkInBook(loanId, customerId)
                .withCustomerName(checkInRequest.customerName());

        return ResponseEntity.ok(checkInResponse);
    }
}

