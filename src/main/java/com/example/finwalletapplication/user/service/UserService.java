package com.example.finwalletapplication.user.service;

import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class UserService {
    private final UserRepository userRepository;
    private final WalletRepository walletRepository;

    public UserService(UserRepository userRepository, WalletRepository walletRepository) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
    }

    @Transactional
    public User register(String email, String phoneNumber) {
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email đã được đăng ký.");
        }

        if (userRepository.existsByPhoneNumber(phoneNumber)) {
            throw new IllegalArgumentException("Số điện thoại đã được đăng ký.");
        }

        User user = userRepository.save(new User(email, phoneNumber));
        walletRepository.save(new Wallet(user));
        return user;
    }

    @Transactional
    public void updateEmail(UUID id,String email) {
        User user = userRepository.findById(id).orElseThrow();
        user.setEmail(email);
    }
}
