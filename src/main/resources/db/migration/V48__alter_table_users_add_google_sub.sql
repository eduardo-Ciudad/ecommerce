ALTER TABLE users
    ADD COLUMN google_sub VARCHAR(255);

ALTER TABLE users
    ADD CONSTRAINT uk_users_google_sub UNIQUE (google_sub);