ALTER TABLE users
    ADD COLUMN display_name VARCHAR(80) NOT NULL,
    ADD CONSTRAINT chk_users_display_name_nonblank CHECK (CHAR_LENGTH(TRIM(display_name)) > 0);
