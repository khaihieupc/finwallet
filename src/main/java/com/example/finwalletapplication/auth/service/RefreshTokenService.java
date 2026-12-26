package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.entity.RefreshToken;
import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
import com.example.finwalletapplication.auth.repository.RefreshTokenRepository;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.exception.InvalidRefreshTokenException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefreshTokenService {
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties jwtProperties;
    private final SecureRandom secureRandom = new SecureRandom();
    private final RefreshTokenFamilyRepository refreshTokenFamilyRepository;

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository, JwtProperties jwtProperties, RefreshTokenFamilyRepository refreshTokenFamilyRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtProperties = jwtProperties;
        this.refreshTokenFamilyRepository = refreshTokenFamilyRepository;
    }

    public String generateToken() {
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
    }

    public String hashToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Token must not be null or blank");
        }
        try {
            MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
            byte[] tokenBytes = token.getBytes(StandardCharsets.UTF_8);
            byte[] hashBytes = messageDigest.digest(tokenBytes);
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is not available", e);
        }
    }

    @Transactional
    public String createRefreshToken(User user) {
        validateUser(user);
        RefreshTokenFamily refreshTokenFamily = new RefreshTokenFamily(user);
        RefreshTokenFamily createdRefreshTokenFamily = refreshTokenFamilyRepository.save(refreshTokenFamily);
        return createTokenInternal(user, createdRefreshTokenFamily).rawToken();
    }

    @Transactional(readOnly = true)
    public RefreshToken validateRefreshToken(String rawToken) {
        RefreshToken refreshToken = findRefreshToken(rawToken);
        validateTokenState(refreshToken);
        return refreshToken;
    }

    @Transactional
    public void revokeRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        String tokenHash = hashToken(rawToken);
        findAndLockFamilyByTokenHash(tokenHash)
                .flatMap(family -> refreshTokenRepository.findByTokenHash(tokenHash))
                .ifPresent(RefreshToken::revoke);
    }

    @Transactional
    public RefreshTokenRotationResult rotateRefreshToken(String rawToken) {
        String tokenHash = validateAndHashToken(rawToken);
        RefreshTokenFamily refreshTokenFamily = lockFamilyByTokenHash(tokenHash);
        RefreshToken refreshToken = findRefreshTokenByHash(tokenHash);
        if (refreshToken.isRotated()) {
            revokeLockedFamily(refreshTokenFamily);
            return RefreshTokenRotationResult.reuseDetected();
        }
        validateTokenState(refreshToken);
        CreatedRefreshToken createdRefreshToken = createTokenInternal(refreshToken.getUser(), refreshTokenFamily);
        refreshToken.rotate(createdRefreshToken.entity());
        return RefreshTokenRotationResult.success(refreshToken.getUser(), createdRefreshToken.rawToken());
    }

    private record CreatedRefreshToken(
            String rawToken,
            RefreshToken entity
    ) {
        @Override
        public String toString() {
            return "CreatedRefreshToken[rawToken=REDACTED]";
        }
    }

    private CreatedRefreshToken createTokenInternal(User user, RefreshTokenFamily refreshTokenFamily) {
        validateUser(user);
        if (refreshTokenFamily == null) {
            throw new IllegalArgumentException("Family must not be null");
        }
        if (refreshTokenFamily.getId() == null) {
            throw new IllegalArgumentException(
                    "Family ID must not be null"
            );
        }
        if (!refreshTokenFamily.isActive()) {
            throw new IllegalArgumentException(
                    "Family must be active"
            );
        }
        long expiration = jwtProperties.getRefreshTokenExpiration();

        if (expiration <= 0) {
            throw new IllegalStateException(
                    "Refresh token expiration must be positive"
            );
        }

        String rawToken = generateToken();
        String tokenHash = hashToken(rawToken);
        Instant expiresAt = Instant.now().plusMillis(expiration);
        RefreshToken refreshToken = refreshTokenRepository.save(new RefreshToken(user, tokenHash, expiresAt, refreshTokenFamily));
        return new CreatedRefreshToken(rawToken, refreshToken);
    }

    @Transactional
    public int revokeTokenFamily(UUID familyId) {
        if (familyId == null) {
            throw new IllegalArgumentException("FamilyId must not be null");
        }

        return refreshTokenFamilyRepository.findByIdForUpdate(familyId)
                .map(this::revokeLockedFamily)
                .orElse(0);
    }

    private RefreshToken findRefreshToken(String rawToken) {
        String tokenHash = validateAndHashToken(rawToken);
        return findRefreshTokenByHash(tokenHash);
    }

    private void validateTokenState(RefreshToken refreshToken) {
        if (!refreshToken.getFamily().isActive()) {
            throw new InvalidRefreshTokenException("Refresh token family is not active");
        }
        if (!refreshToken.isActive()) {
            throw new InvalidRefreshTokenException("Refresh token is not active");
        }
        if (!UserStatus.ACTIVE.equals(refreshToken.getUser().getStatus())) {
            throw new InvalidRefreshTokenException("User is not active");
        }
    }

    private void validateUser(User user) {
        if (user == null) {
            throw new IllegalArgumentException("User must not be null");
        }
        if (user.getId() == null) {
            throw new IllegalArgumentException("User Id must not be null");
        }
        if (!UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new IllegalArgumentException("User must be active");
        }
    }

    private String validateAndHashToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException("Token must not be null or blank");
        }
        return hashToken(rawToken);
    }

    private RefreshToken findRefreshTokenByHash(String tokenHash) {
        return refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidRefreshTokenException("Refresh token not found"));
    }

    private int revokeLockedFamily(RefreshTokenFamily family) {
        family.revoke();
        return refreshTokenRepository.revokeAllByFamilyId(family.getId(), family.getRevokedAt());
    }

    private RefreshTokenFamily lockFamilyByTokenHash(String tokenHash) {
        return findAndLockFamilyByTokenHash(tokenHash).orElseThrow(() -> new InvalidRefreshTokenException("Refresh token family not found"));
    }


    private Optional<RefreshTokenFamily> findAndLockFamilyByTokenHash(
            String tokenHash
    ) {
        return refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)
                .flatMap(refreshTokenFamilyRepository::findByIdForUpdate);
    }

    @Transactional
    public void revokeTokenFamilyByRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String tokenHash = hashToken(rawToken);
        findAndLockFamilyByTokenHash(tokenHash).ifPresent(this::revokeLockedFamily);
    }
}
