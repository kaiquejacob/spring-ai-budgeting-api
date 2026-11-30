ALTER TABLE transaction_entity MODIFY category ENUM('AUTO','GROCERIES','PHARMA','OTHER') DEFAULT NULL;
ALTER TABLE pending_transactions MODIFY category ENUM('AUTO','GROCERIES','PHARMA','OTHER') NOT NULL;
ALTER TABLE conversation_sessions
    MODIFY pending_category ENUM('AUTO','GROCERIES','PHARMA','OTHER') DEFAULT NULL,
    DROP CHECK conversation_sessions_chk_1,
    ADD CONSTRAINT conversation_sessions_chk_1 CHECK (last_category BETWEEN 0 AND 3);

CREATE TABLE transaction_drafts (
    token BINARY(16) NOT NULL PRIMARY KEY,
    user_id BINARY(16) NOT NULL,
    origin ENUM('AUDIO','RECEIPT') NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    description VARCHAR(255),
    amount_in_cents BIGINT,
    occurred_on DATE,
    type ENUM('EXPENSE','INCOME'),
    category ENUM('AUTO','GROCERIES','PHARMA','OTHER'),
    CONSTRAINT fk_transaction_drafts_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    INDEX idx_transaction_drafts_expires_at (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
