package com.example.finwalletapplication.wallet.repository;

import com.example.finwalletapplication.wallet.entity.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {

    Optional<Wallet> findByUser_Id(UUID userId);

    boolean existsByUser_Id(UUID userId);

    Optional<Wallet> findByIdAndUser_Id(UUID id, UUID userId);
}
