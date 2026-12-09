CREATE TABLE cash_register (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NULL,
    business_date DATE NOT NULL,
    opening_balance DECIMAL(12, 2) NOT NULL,
    opened_at DATETIME(6) NOT NULL,
    opened_by VARCHAR(80) NOT NULL,
    status VARCHAR(10) NOT NULL,
    closed_at DATETIME(6) NULL,
    closed_by VARCHAR(80) NULL,
    closing_count DECIMAL(12, 2) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_cash_register_business_date UNIQUE (business_date)
);

CREATE TABLE cash_register_movement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NULL,
    cash_register_id BIGINT NOT NULL,
    sale_id BIGINT NULL,
    account_movement_id BIGINT NULL,
    movement_date DATETIME(6) NOT NULL,
    movement_type VARCHAR(10) NOT NULL,
    origin VARCHAR(20) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    description VARCHAR(500) NOT NULL,
    created_by VARCHAR(80) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_cash_register_movement_sale UNIQUE (sale_id),
    CONSTRAINT uk_cash_register_movement_account UNIQUE (account_movement_id),
    CONSTRAINT fk_cash_register_movement_register
        FOREIGN KEY (cash_register_id) REFERENCES cash_register (id),
    INDEX idx_cash_register_movement_register_date (cash_register_id, movement_date)
);

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.tables
     WHERE table_schema = DATABASE() AND table_name = 'sale') = 1,
    'ALTER TABLE cash_register_movement ADD CONSTRAINT fk_cash_register_movement_sale
     FOREIGN KEY (sale_id) REFERENCES sale (id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.tables
     WHERE table_schema = DATABASE() AND table_name = 'customer_account_movement') = 1,
    'ALTER TABLE cash_register_movement ADD CONSTRAINT fk_cash_register_movement_account
     FOREIGN KEY (account_movement_id) REFERENCES customer_account_movement (id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
