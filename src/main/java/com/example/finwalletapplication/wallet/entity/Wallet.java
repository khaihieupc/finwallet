package com.example.finwalletapplication.wallet.entity;

import com.example.finwalletapplication.common.exception.BalanceLimitExceededException;
import com.example.finwalletapplication.common.exception.InsufficientBalanceException;
import com.example.finwalletapplication.common.exception.WalletLockedException;
import com.example.finwalletapplication.common.money.VndMoney;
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
    private static final String INVALID_AMOUNT = "Số tiền không hợp lệ";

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

    public boolean isActive() {
        return this.status == WalletStatus.ACTIVE;
    }

    public boolean isLocked() {
        return this.status == WalletStatus.LOCKED;
    }

    public void lock() {
        status = WalletStatus.LOCKED;
    }

    public void unlock() {
        status = WalletStatus.ACTIVE;
    }

    public void credit(BigDecimal amount) {
        validateActiveWallet();
        BigDecimal normalizedAmount = VndMoney.validateAndNormalize(amount, false, INVALID_AMOUNT);

        BigDecimal newBalance = balance.add(normalizedAmount);
        if (newBalance.compareTo(VndMoney.MAX_BALANCE) > 0) {
            throw new BalanceLimitExceededException("Số dư sau khi nạp vượt giới hạn");
        }
        balance = newBalance;
    }

    public void debit(BigDecimal amount) {
        validateActiveWallet();
        BigDecimal normalizedAmount = VndMoney.validateAndNormalize(amount, false, INVALID_AMOUNT);
        if (balance.compareTo(normalizedAmount) < 0) {
            throw new InsufficientBalanceException("Không đủ số dư");
        }
        balance = balance.subtract(normalizedAmount);
    }

    private void validateActiveWallet() {
        if (this.status != WalletStatus.ACTIVE) {
            throw new WalletLockedException("Ví đã bị khóa");
        }
    }

}
