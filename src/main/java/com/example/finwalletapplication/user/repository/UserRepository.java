package com.example.finwalletapplication.user.repository;

import com.example.finwalletapplication.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByPhoneNumber(String phoneNumber);

    @Query("""
        SELECT u FROM User u
        JOIN FETCH u.wallet
        WHERE u.id = :id
        """)
    Optional<User> findByIdWithWallet(@Param("id") UUID id);
}
