package com.example.finwalletapplication.wallet.controller;

import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.wallet.dto.WalletResponse;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.service.WalletService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/wallets")
public class AdminWalletController {
    private final WalletService walletService;

    public AdminWalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PatchMapping("/{walletId}/lock")
    public ApiResponse<WalletResponse> lockWallet(
            @AuthenticationPrincipal UUID adminId,
            @PathVariable("walletId") UUID walletId) {
        Wallet wallet = walletService.lockWallet(adminId, walletId);
        return new ApiResponse<>(HttpStatus.OK.value()
                , "Wallet locked successfully"
                , WalletResponse.from(wallet));
    }
    @PatchMapping("/{walletId}/unlock")
    public ApiResponse<WalletResponse> unlockWallet(
            @AuthenticationPrincipal UUID adminId,
            @PathVariable("walletId") UUID walletId) {
        Wallet wallet = walletService.unlockWallet(adminId, walletId);
        return new ApiResponse<>(HttpStatus.OK.value()
                , "Wallet unlocked successfully"
                , WalletResponse.from(wallet));
    }
}
