package com.fenix.bibliotech.service;

import com.fenix.bibliotech.config.TestcontainersConfiguration;
import com.fenix.bibliotech.domain.model.Book;
import com.fenix.bibliotech.domain.model.BookLicense;
import com.fenix.bibliotech.domain.model.Loan;
import com.fenix.bibliotech.dto.request.LoanRequestDTO;
import com.fenix.bibliotech.factory.BookFactory;
import com.fenix.bibliotech.repository.BookLicenseRepository;
import com.fenix.bibliotech.repository.BookRepository;
import com.fenix.bibliotech.repository.LoanRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LoanConcurrencyIT {

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private BookLicenseRepository bookLicenseRepository;

    @Autowired
    private LoanRepository loanRepository;

    @Autowired
    private LoanService loanService;

    @AfterEach
    void tearDown() {
        loanRepository.deleteAllInBatch();
        bookLicenseRepository.deleteAllInBatch();
        bookRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("Deve realizar apenas um empréstimo e retornar indisponível para as outras quando houver múltiplas requisições simultâneas disputando a mesma licença")
    void shouldAllowOnlyOneLoanWhenMultipleRequestsCompeteForSameLicense() throws InterruptedException {
        // GIVEN
        Book book = bookRepository.save(BookFactory.BookValid1());
        BookLicense license = bookLicenseRepository.save(BookFactory.getBookLicense(book, "LIC1"));

        int numberOfThreads = 10; // Alinhado ao tamanho padrão do pool HikariCP (10 conexões)
        CountDownLatch readyLatch = new CountDownLatch(numberOfThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(numberOfThreads);

        AtomicInteger successCount = new AtomicInteger(0);
        Queue<Exception> errors = new ConcurrentLinkedQueue<>();

        ExecutorService executor = Executors.newFixedThreadPool(numberOfThreads);
        try {
            for (int i = 0; i < numberOfThreads; i++) {
                final String customerName = "Customer" + (i + 1);
                executor.submit(() -> {
                    try {
                        readyLatch.countDown();
                        startLatch.await();
                        loanService.checkoutBook(new LoanRequestDTO(book.getId(), customerName));
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (Exception e) {
                        errors.add(e);
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            // WHEN
            assertThat(readyLatch.await(10, TimeUnit.SECONDS))
                    .as("Todas as threads deveriam estar prontas antes da largada simultânea")
                    .isTrue();

            startLatch.countDown();

            assertThat(doneLatch.await(15, TimeUnit.SECONDS))
                    .as("Todas as threads deveriam concluir dentro do tempo limite")
                    .isTrue();
        } finally {
            executor.shutdownNow();
        }

        // THEN
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(errors).hasSize(numberOfThreads - 1);

        List<Loan> persistedLoans = loanRepository.findAll();
        assertThat(persistedLoans)
                .hasSize(1)
                .first()
                .satisfies(loan -> {
                    assertThat(loan.getBookLicense().getId()).isEqualTo(license.getId());
                    assertThat(loan.getReturnDate()).isNull();
                });
    }
}

