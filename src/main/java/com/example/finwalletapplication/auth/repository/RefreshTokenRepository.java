package com.example.finwalletapplication.auth.repository;

import com.example.finwalletapplication.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
     Optional<RefreshToken> findByTokenHash(String  tokenHash);
     List<RefreshToken> findAllByUser_Id(UUID userId);
     List<RefreshToken> findAllByFamily_Id(UUID familyId);
     List<RefreshToken> findAllByFamily_IdAndRevokedAtIsNull(UUID familyId);
     List<RefreshToken> findAllByUser_IdAndRevokedAtIsNull(UUID userId);
     @Transactional
     long deleteByExpiresAtBefore(Instant expiresAt);

     @Transactional
     @Modifying(
             flushAutomatically = true,
             clearAutomatically = true
     )
     @Query("""
             UPDATE RefreshToken rt
             SET rt.revokedAt = :revokedAt
             WHERE rt.family.id = :familyId
               AND rt.revokedAt IS NULL
             """)
     int revokeAllByFamilyId(
             @Param("familyId") UUID familyId,
             @Param("revokedAt") Instant revokedAt
     );

     @Query("""
             SELECT rt.family.id
             FROM RefreshToken rt
             WHERE rt.tokenHash = :tokenHash
             """)
     Optional<UUID> findFamilyIdByTokenHash(@Param("tokenHash") String tokenHash);
}
