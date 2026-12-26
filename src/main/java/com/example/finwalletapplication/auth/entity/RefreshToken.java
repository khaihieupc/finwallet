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
@Table(name = "refresh_tokens")
public class RefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = LAZY, optional = false)
    @JoinColumn(name = "family_id", nullable = false, updatable = false)
    private RefreshTokenFamily family;

    @ManyToOne(fetch = LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @OneToOne(fetch = LAZY)
    @JoinColumn(name = "replaced_by_token_id", unique = true)
    private RefreshToken replacedByToken;

    protected RefreshToken() {
    }

    public RefreshToken(User user, String tokenHash, Instant expiresAt, RefreshTokenFamily family) {
        this.family = Objects.requireNonNull(family, "family must not be null");
        this.user = Objects.requireNonNull(user, "user must not be null");
        this.tokenHash = Objects.requireNonNull(tokenHash, "tokenHash must not be null");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");

        UUID userId = user.getId();
        UUID familyUserId = family.getUser().getId();
        if (userId == null || familyUserId == null) {
            throw new IllegalArgumentException("User ID must not be null");
        }
        if (!userId.equals(familyUserId)) {
            throw new IllegalArgumentException("Token and family must belong to the same user");
        }
    }


    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isActive() {
        return !isExpired() && !isRevoked();
    }

    public void revoke() {
        if (revokedAt == null) {
            revokedAt = Instant.now();
        }
    }

    public boolean isExpired() {
        return !expiresAt.isAfter(Instant.now());
    }

    public void rotate(RefreshToken newToken) {
        if (!isActive()) {
            throw new IllegalStateException(
                    "Refresh token is not active"
            );
        }
        if (newToken == null) {
            throw new IllegalArgumentException("New token must not be null");
        }
        if (this == newToken || (id != null && id.equals(newToken.getId()))
                || tokenHash.equals(newToken.getTokenHash())) {
            throw new IllegalArgumentException("New token must be different from current token");
        }
        UUID userId = user.getId();
        UUID newUserId = newToken.getUser().getId();

        if (userId == null || !userId.equals(newUserId)) {
            throw new IllegalArgumentException(
                    "New token must belong to the same user"
            );
        }
        if (!isSameFamily(newToken)) {
            throw new IllegalArgumentException("New token must belong to the same family");
        }
        if (!newToken.isActive()) {
            throw new IllegalArgumentException("New token is not active");
        }

        revoke();
        replacedByToken = newToken;
    }

    private boolean isSameFamily(RefreshToken other) {
        if (family == other.getFamily()) {
            return true;
        }
        UUID familyId = getFamilyId();
        return familyId != null && familyId.equals(other.getFamilyId());
    }

    public boolean isRotated() {
        return isRevoked() && replacedByToken != null;
    }

    public UUID getFamilyId() {
        return family.getId();
    }

}
