CREATE TABLE refresh_token_families
(
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT uk_refresh_token_families_id_user_id UNIQUE (id, user_id)
);

CREATE INDEX idx_refresh_token_families_user_id
    ON refresh_token_families (user_id);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM refresh_tokens
        GROUP BY family_id
        HAVING COUNT(DISTINCT user_id) > 1
    ) THEN
        RAISE EXCEPTION 'A refresh token family belongs to multiple users';
    END IF;
END;
$$;

INSERT INTO refresh_token_families (id, user_id, created_at)
SELECT family_id, user_id, MIN(created_at)
FROM refresh_tokens
GROUP BY family_id, user_id;

ALTER TABLE refresh_tokens
    ADD CONSTRAINT fk_refresh_tokens_family_user
        FOREIGN KEY (family_id, user_id)
        REFERENCES refresh_token_families (id, user_id);

