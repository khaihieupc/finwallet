package com.example.finwalletapplication.auth.repository;

import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenFamilyRepository extends JpaRepository<RefreshTokenFamily, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM RefreshTokenFamily f WHERE f.id = :id")
    Optional<RefreshTokenFamily> findByIdForUpdate(@Param("id") UUID id);

    List<RefreshTokenFamily> findAllByUser_Id(UUID userId);

    List<RefreshTokenFamily> findAllByUser_IdAndRevokedAtIsNull(UUID userId);
}
