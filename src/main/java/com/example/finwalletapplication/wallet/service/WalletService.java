package com.example.finwalletapplication.wallet.service;

import com.example.finwalletapplication.common.exception.WalletNotFoundException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.service.UserService;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class WalletService {
    private final WalletRepository walletRepository;
    private final UserService userService;

    public WalletService(WalletRepository walletRepository, UserService userService) {
        this.walletRepository = walletRepository;
        this.userService = userService;
    }

    @Transactional(readOnly = true)
    public Wallet getCurrentWallet(UUID userId) {
        userService.getCurrentUser(userId);
        return walletRepository.findByUser_Id(userId)
                .orElseThrow(() ->
                        new WalletNotFoundException("Wallet not found"));
    }

}
