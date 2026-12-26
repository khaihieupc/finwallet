ALTER TABLE refresh_tokens
    ADD COLUMN family_id UUID;

WITH RECURSIVE token_family AS (SELECT rt.id, rt.id AS family_id, rt.replaced_by_token_id
                                FROM refresh_tokens rt
                                WHERE NOT EXISTS (SELECT 1
                                                  FROM refresh_tokens parent
                                                  WHERE parent.replaced_by_token_id = rt.id)

                                UNION ALL

                                SELECT rt.id, tf.family_id, rt.replaced_by_token_id
                                FROM refresh_tokens rt
                                         JOIN token_family tf ON tf.replaced_by_token_id = rt.id)
UPDATE refresh_tokens rt
SET family_id = tf.family_id
FROM token_family tf
WHERE rt.id = tf.id;

DO
$$
    BEGIN
        -- Kiểm tra Family ID bị thiếu
        IF
            EXISTS (SELECT 1
                    FROM refresh_tokens
                    WHERE family_id IS NULL) THEN
            RAISE EXCEPTION 'Refresh token family backfill failed';
        END IF;

        -- Kiểm tra tính nhất quán của Token Family
        IF EXISTS (
            SELECT 1
            FROM refresh_tokens parent
            JOIN refresh_tokens child
                ON parent.replaced_by_token_id = child.id
            WHERE parent.user_id <> child.user_id
               OR parent.family_id <> child.family_id
        ) THEN
            RAISE EXCEPTION 'Invalid refresh token family relationship';
        END IF;
    END;
$$;

ALTER TABLE refresh_tokens
    ALTER COLUMN family_id SET NOT NULL;

CREATE INDEX idx_refresh_tokens_family_id
    ON refresh_tokens (family_id);
