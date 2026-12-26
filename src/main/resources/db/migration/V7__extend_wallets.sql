ALTER TABLE wallets
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_wallets_status CHECK (status IN ('ACTIVE', 'LOCKED')),
    ADD CONSTRAINT chk_wallets_currency CHECK (currency = 'VND'),
    ADD CONSTRAINT chk_wallets_version CHECK (version >= 0);