package com.example.finwalletapplication.auth.entity;

import com.example.finwalletapplication.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import static jakarta.persistence.FetchType.LAZY;

@Getter
@Entity
@Table(name = "refresh_token_families")
public class RefreshTokenFamily {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public RefreshTokenFamily(User user){
        this.user = Objects.requireNonNull(user,"User must not be null");
    }
    protected  RefreshTokenFamily() {

    }
    public boolean isRevoked(){
        return revokedAt != null;
    }
    public boolean isActive(){
        return !isRevoked();
    }
    public void revoke() {
        if (revokedAt == null) {
            revokedAt = Instant.now();
        }
    }
}
