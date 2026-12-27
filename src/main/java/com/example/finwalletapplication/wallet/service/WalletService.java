package com.example.finwalletapplication.wallet.service;

import com.example.finwalletapplication.common.exception.WalletNotFoundException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.service.UserService;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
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

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Wallet lockWallet(UUID adminId, UUID walletId) {
        Wallet wallet = getWalletForAdmin(adminId, walletId);
        wallet.lock();
        walletRepository.flush();
        return wallet;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Wallet unlockWallet(UUID adminId, UUID walletId) {
        Wallet wallet = getWalletForAdmin(adminId, walletId);
        wallet.unlock();
        walletRepository.flush();
        return wallet;
    }

    private Wallet getWalletForAdmin(UUID adminId, UUID walletId) {
        User admin = userService.getCurrentUser(adminId);
        if (admin.getRole() != UserRole.ADMIN) {
            throw new AccessDeniedException("Access denied");
        }

        return walletRepository.findById(walletId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found"));
    }

}
