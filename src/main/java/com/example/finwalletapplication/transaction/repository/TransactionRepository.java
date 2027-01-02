package com.example.finwalletapplication.transaction.repository;

import com.example.finwalletapplication.transaction.entity.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {
    Optional<Transaction> findByWallet_IdAndIdempotencyKey(UUID wallet_Id, String idempotencyKey);

    Page<Transaction> findByWallet_IdOrderByCreatedAtDescIdDesc(Pageable pageable, UUID wallet_Id);
    Optional<Transaction> findByIdAndWallet_Id(UUID id, UUID wallet_Id);
}
