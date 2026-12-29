CREATE TABLE transactions(
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        wallet_id UUID NOT NULL REFERENCES wallets(id),
        type VARCHAR(20) NOT NULL ,
        amount NUMERIC(19,2) NOT NULL ,
        currency VARCHAR(3) NOT NULL ,
        balance_before NUMERIC(19,2) NOT NULL ,
        balance_after NUMERIC(19,2) NOT NULL ,
        idempotency_key VARCHAR(100) NOT NULL ,
        created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uk_transactions_wallet_idempotency_key UNIQUE (wallet_id, idempotency_key),
        CONSTRAINT chk_transactions_type CHECK ( type IN ('DEPOSIT','WITHDRAW') ),
        CONSTRAINT chk_transactions_currency CHECK ( currency = 'VND' ),
        CONSTRAINT chk_transactions_amount CHECK (amount > 0 AND amount = TRUNC(amount) AND amount <> 'NaN'::numeric),
        CONSTRAINT chk_transactions_balance_before CHECK(balance_before >= 0 AND balance_before = TRUNC(balance_before) AND balance_before <> 'NaN'::numeric ),
        CONSTRAINT chk_transactions_balance_after CHECK(balance_after >= 0 AND balance_after = TRUNC(balance_after) AND balance_after <> 'NaN'::numeric)      ,
        CONSTRAINT chk_transactions_balance_integrity CHECK((balance_after = balance_before + amount AND type = 'DEPOSIT') OR (balance_after = balance_before - amount AND type = 'WITHDRAW') ),
        CONSTRAINT chk_transactions_idempotency_key  CHECK (idempotency_key !~ '^[[:space:]]*$')
                         );
CREATE INDEX idx_transactions_wallet_created_at_id
    ON transactions (wallet_id, created_at DESC, id DESC);