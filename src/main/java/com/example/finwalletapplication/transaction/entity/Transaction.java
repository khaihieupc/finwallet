package com.example.finwalletapplication.transaction.entity;

import com.example.finwalletapplication.common.money.VndMoney;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.wallet.entity.Wallet;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "transactions")
public class Transaction {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private TransactionType type;
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "balance_before", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceBefore;
    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;
    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Transaction() {
    }

    public Transaction(Wallet wallet, TransactionType type, BigDecimal amount,
                       BigDecimal balanceBefore, BigDecimal balanceAfter, String idempotencyKey) {
        this.wallet = Objects.requireNonNull(wallet, "Wallet must not be null");
        this.type = Objects.requireNonNull(type, "Transaction type must not be null");
        this.amount = VndMoney.validateAndNormalize(amount, false, "Amount is invalid");
        this.balanceBefore = VndMoney.validateAndNormalize(balanceBefore, true, "Balance before is invalid");
        this.balanceAfter = VndMoney.validateAndNormalize(balanceAfter, true, "Balance after is invalid");
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.codePointCount(0, idempotencyKey.length()) > 100) {
            throw new IllegalArgumentException("Idempotency key must be non-blank and at most 100 characters");
        }

        BigDecimal expectedBalanceAfter = switch (type) {
            case DEPOSIT -> this.balanceBefore.add(this.amount);
            case WITHDRAW -> this.balanceBefore.subtract(this.amount);
        };
        if (this.balanceAfter.compareTo(expectedBalanceAfter) != 0) {
            throw new IllegalArgumentException("Balance after does not match the transaction");
        }

        this.currency = wallet.getCurrency();
        this.idempotencyKey = idempotencyKey;
    }

}
