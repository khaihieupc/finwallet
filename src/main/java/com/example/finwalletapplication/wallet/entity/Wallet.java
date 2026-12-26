package com.example.finwalletapplication.wallet.entity;

import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "wallets")
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WalletStatus status = WalletStatus.ACTIVE;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "VND";

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = new BigDecimal("0.00");

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Wallet() {
    }

    public Wallet(User user) {
        this.user = Objects.requireNonNull(user, "User must not be null");
    }

    public void credit(BigDecimal amount) {
        this.balance = this.balance.add(amount);
    }

    public void debit(BigDecimal amount) {
        this.balance = this.balance.subtract(amount);
    }

    public boolean isActive() {
        return this.status ==WalletStatus.ACTIVE;
    }

    public boolean isLocked() {
        return this.status ==WalletStatus.LOCKED;
    }

    public void lock() {
        status = WalletStatus.LOCKED;
    }

    public void unlock() {
        status = WalletStatus.ACTIVE;
    }
}
