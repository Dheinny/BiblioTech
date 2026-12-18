CREATE TABLE book (
    id      UUID         NOT NULL,
    title   VARCHAR(255) NOT NULL,
    author  VARCHAR(255) NOT NULL,
    isbn    VARCHAR(255),
    pages   INTEGER,
    summary TEXT,
    CONSTRAINT pk_book PRIMARY KEY (id),
    CONSTRAINT uk_book_isbn UNIQUE (isbn)
);

CREATE TABLE book_license (
    id           UUID         NOT NULL,
    license_code VARCHAR(255) NOT NULL,
    book_id      UUID         NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT pk_book_license PRIMARY KEY (id),
    CONSTRAINT uk_book_license_license_code UNIQUE (license_code),
    CONSTRAINT fk_book_license_book FOREIGN KEY (book_id) REFERENCES book (id)
);

CREATE TABLE loan (
    id              UUID NOT NULL,
    customer_id     UUID NOT NULL,
    loan_date       DATE NOT NULL,
    due_date        DATE NOT NULL,
    return_date     DATE,
    book_license_id UUID NOT NULL,
    CONSTRAINT pk_loan PRIMARY KEY (id),
    CONSTRAINT fk_loan_book_license FOREIGN KEY (book_license_id) REFERENCES book_license (id)
);

-- PostgreSQL não cria índices automaticamente em colunas de Foreign Key.
-- Esses índices aceleram countByBookIdAndActiveTrue, findAvailableLicense e existsByBookLicenseAndReturnDateIsNull.
CREATE INDEX idx_book_license_book_id ON book_license (book_id);
CREATE INDEX idx_loan_book_license_id ON loan (book_license_id);
