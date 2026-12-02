BEGIN;

CREATE TABLE IF NOT EXISTS password_recovery_tokens (
    user_id BIGINT PRIMARY KEY REFERENCES usuarios(id) ON DELETE CASCADE,
    digest VARCHAR(64) NOT NULL UNIQUE,
    username VARCHAR(255) NOT NULL,
    account_version BIGINT NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

COMMIT;
