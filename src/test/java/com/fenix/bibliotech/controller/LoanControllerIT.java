package com.fenix.bibliotech.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fenix.bibliotech.config.TestcontainersConfiguration;
import com.fenix.bibliotech.domain.constant.LoanConflictScenario;
import com.fenix.bibliotech.domain.constant.LoanNotFoundScenario;
import com.fenix.bibliotech.domain.helper.CustomerIdentifier;
import com.fenix.bibliotech.domain.model.Book;
import com.fenix.bibliotech.domain.model.BookLicense;
import com.fenix.bibliotech.domain.model.Loan;
import com.fenix.bibliotech.dto.request.LoanCheckInRequestDTO;
import com.fenix.bibliotech.dto.request.LoanRequestDTO;
import com.fenix.bibliotech.factory.LoanIntegrationFactory;
import com.fenix.bibliotech.repository.LoanRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@Import({LoanIntegrationFactory.class, TestcontainersConfiguration.class})
class LoanControllerIT {
    private static final String BASE_URL = "/api/v1/loans";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LoanIntegrationFactory loanFactory;

    @Autowired
    private LoanRepository loanRepository;

    @Autowired
    private MessageSource messageSource;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private Clock clock;

    @Test
    @DisplayName("Deve registrar novo empréstimo com sucesso")
    void shouldReturn201WhenCreateLoanWithSuccess() throws Exception {
        // GIVEN
        Book book = loanFactory.createBookBase();
        BookLicense bkLicense = loanFactory.createBookLicense(book);
        String customerName = "Customer1";
        LoanRequestDTO loanRequest = LoanRequestDTO.builder()
                .bookId(book.getId())
                .customerName(customerName)
                .build();
        UUID customerIdExpected = CustomerIdentifier.generateId(customerName);

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loanRequest)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(header().string("Location", containsString("/api/v1/loans/")))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.customerId").value(customerIdExpected.toString()))
                .andExpect(jsonPath("$.customerName").value(customerName))
                .andExpect(jsonPath("$.bookTitle").value(book.getTitle()))
                .andExpect(jsonPath("$.licenseCode").value(bkLicense.getLicenseCode()))
                .andExpect(jsonPath("$.loanDate").isNotEmpty())
                .andExpect(jsonPath("$.dueDate").isNotEmpty());

        List<Loan> loan = loanRepository.findAll();

        assertThat(loan).hasSize(1).first()
                .satisfies(l -> {
                    assertThat(l.getBookLicense())
                            .hasFieldOrPropertyWithValue("licenseCode", bkLicense.getLicenseCode())
                            .extracting(BookLicense::getBook)
                            .hasFieldOrPropertyWithValue("title", book.getTitle());
                    assertThat(l.getDueDate()).isAfter(l.getLoanDate());
                    assertThat(l.getReturnDate()).isNull();
                });
    }

    @ParameterizedTest
    @MethodSource("com.fenix.bibliotech.controller.LoanControllerIT#invalidLoanRequestProvider")
    @DisplayName("Não deve permitir criar um empréstimo com campos inválidos")
    void shouldReturn400WhenLoanFieldsAreInvalid(LoanRequestDTO loanRequest, String expectedField, String errorMessageCode) throws Exception {
        // WHEN
        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loanRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$." + expectedField).value(getMessage(errorMessageCode)));

        // THEN
        assertThat(loanRepository.findAll()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(LoanNotFoundScenario.class)
    @DisplayName("Não deve ser possível emprestar um livro que não faz parte do acervo " +
            "(não cadastrado ou sem licenças ativas)")
    void shouldReturn404WhenBookHasNoEligibleLicensesForLoan(LoanNotFoundScenario scenario) throws Exception {
        // GIVEN
        Map<LoanNotFoundScenario, UUID> notFoundMap = loanFactory.createBookByNotFoundScenarioMap();

        LoanRequestDTO loanRequest = LoanRequestDTO.builder()
                .bookId(notFoundMap.get(scenario))
                .customerName("Customer1")
                .build();

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loanRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(HttpStatus.NOT_FOUND.value()))
                .andExpect(jsonPath("$.message")
                        .value(getMessage(scenario.getExpectedMessageCode(), loanRequest.bookId())));
    }

    @ParameterizedTest
    @EnumSource(LoanConflictScenario.class)
    @DisplayName("Não deve permitir emprestar um livro do acervo quando " +
            "todas licenças ativas estiverem emprestadas")
    void shouldReturn409WhenBookHasAllLicensesBusy(LoanConflictScenario scenario) throws Exception {
        // GIVEN
        Map<LoanConflictScenario, UUID> conflictMap = loanFactory.createBookByConflictScenarioMap();

        LoanRequestDTO loanRequest = LoanRequestDTO.builder()
                .bookId(conflictMap.get(scenario))
                .customerName("Customer1")
                .build();

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loanRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(HttpStatus.CONFLICT.value()))
                .andExpect(jsonPath("$.message")
                        .value(getMessage(scenario.getExpectedMessageCode(), loanRequest.bookId())));
    }

    @Test
    @DisplayName("Deve concluir a devolução do empréstimo com sucesso")
    void shouldReturn200WhenCheckInBookWithSuccess() throws Exception {
        // GIVEN
        String customerName = "Customer1";
        Book book = loanFactory.createBookBase();
        BookLicense bkLicense = loanFactory.createBookLicense(book);
        UUID customerId = CustomerIdentifier.generateId(customerName);
        Loan loan = loanFactory.createLoanFactory(customerId, bkLicense);
        UUID loanId = loan.getId();
        LocalDate expectedLoanDate = loan.getLoanDate();
        LocalDate expectedDueDate = loan.getDueDate();
        LocalDate expectedReturnDate = LocalDate.now(clock);
        String expectedBookTitle = book.getTitle();
        LoanCheckInRequestDTO checkInRequest = LoanCheckInRequestDTO.builder()
                .customerName(customerName)
                .build();

        // WHEN & THEN
        mockMvc.perform(patch(BASE_URL+"/{id}/check-in", loanId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkInRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(loanId.toString()))
                .andExpect(jsonPath("$.bookTitle").value(expectedBookTitle))
                .andExpect(jsonPath("$.customerName").value(customerName))
                .andExpect(jsonPath("$.loanDate").value(expectedLoanDate.toString()))
                .andExpect(jsonPath("$.dueDate").value(expectedDueDate.toString()))
                .andExpect(jsonPath("$.returnDate").value(expectedReturnDate.toString()));

        Loan persistedLoan = loanRepository.findById(loanId).orElseThrow();
        assertThat(persistedLoan.getReturnDate()).isEqualTo(expectedReturnDate);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Não deve permitir a devolução quando o nome do cliente estiver nulo, vazio ou em branco")
    void shouldReturn400WhenCheckInBookFieldsAreInvalid(String invalidCustomerName) throws Exception {
        // GIVEN
        UUID loanId = UUID.randomUUID();
        LoanCheckInRequestDTO checkInInvalidRequest = LoanCheckInRequestDTO.builder()
                .customerName(invalidCustomerName)
                .build();

        // WHEN & THEN
        mockMvc.perform(patch(BASE_URL+"/{id}/check-in", loanId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkInInvalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.customerName").value(getMessage("customer.identification.required")));
    }

    @Test
    @DisplayName("Não deve permitir que um cliente devolva um empréstimo de outro cliente")
    void shouldReturn403WhenCheckingInAnotherCustomerLoan() throws Exception {
        // GIVEN
        String customerName = "Customer1";
        String ownerCustomerName = "Customer2";
        Book book = loanFactory.createBookBase();
        BookLicense bkLicense = loanFactory.createBookLicense(book);
        UUID customerId = CustomerIdentifier.generateId(ownerCustomerName);
        Loan loan = loanFactory.createLoanFactory(customerId, bkLicense);
        LoanCheckInRequestDTO checkInRequest = LoanCheckInRequestDTO.builder()
                .customerName(customerName)
                .build();

        mockMvc.perform(patch(BASE_URL+"/{id}/check-in", loan.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkInRequest)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath("$.message")
                        .value(getMessage("loan.checkin.not.owner")));

        Loan persistedLoan = loanRepository.findById(loan.getId()).orElseThrow();
        assertThat(persistedLoan.getReturnDate()).isNull();
    }

    @Test
    @DisplayName("Não deve ser possível a devolução de um empréstimo que não existe.")
    void shouldReturn404WhenCheckingInNonExistentLoan() throws Exception {
        // GIVEN
        String customerName = "Customer1";
        UUID nonExistentLoanId = UUID.randomUUID();
        LoanCheckInRequestDTO checkInRequest = LoanCheckInRequestDTO.builder()
                .customerName(customerName)
                .build();

        // WHEN & THEN
        mockMvc.perform(patch(BASE_URL+"/{id}/check-in", nonExistentLoanId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkInRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(HttpStatus.NOT_FOUND.value()))
                .andExpect(jsonPath("$.message")
                        .value(getMessage("loan.checkin.non.existent")));
    }

    @Test
    @DisplayName("Não deve permitir devolver um empréstimo que já foi devolvido anteriormente")
    void shouldReturn409WhenCheckingInAlreadyCheckedInLoan() throws Exception {
        // GIVEN
        String customerName = "Customer1";
        Book book = loanFactory.createBookBase();
        BookLicense bkLicense = loanFactory.createBookLicense(book);
        UUID customerId = CustomerIdentifier.generateId(customerName);
        Loan loan = loanFactory.createCheckedInLoan(customerId, bkLicense);

        LoanCheckInRequestDTO checkInRequest = LoanCheckInRequestDTO.builder()
                .customerName(customerName)
                .build();

        mockMvc.perform(patch(BASE_URL+"/{id}/check-in", loan.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(checkInRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(HttpStatus.CONFLICT.value()))
                .andExpect(jsonPath("$.message")
                        .value(getMessage("loan.already.checked.in")));
    }

    private static Stream<Arguments> invalidLoanRequestProvider() {
        return Stream.of(
                Arguments.of(new LoanRequestDTO(null, "Customer1"),
                        "bookId",
                        "book.id.required"),
                Arguments.of(new LoanRequestDTO(UUID.randomUUID(), null),
                        "customerName",
                        "customer.identification.required"),
                Arguments.of(new LoanRequestDTO(UUID.randomUUID(), ""),
                        "customerName",
                        "customer.identification.required"),
                Arguments.of(new LoanRequestDTO(UUID.randomUUID(), "   "),
                        "customerName",
                        "customer.identification.required")
        );
    }

    private String getMessage(String code, Object... args) {
        return messageSource.getMessage(
                code, args, Locale.of("pt", "BR"));
    }
}