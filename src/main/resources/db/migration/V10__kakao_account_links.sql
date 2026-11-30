CREATE TABLE kakao_account_link (
    provider_id VARCHAR(255) PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES users(id)
);
