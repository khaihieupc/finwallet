package com.example.finwalletapplication.wallet.controller;

import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.wallet.dto.WalletResponse;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.service.WalletService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {
    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/me")
    public ApiResponse<WalletResponse> getCurrentWallet(
            @AuthenticationPrincipal UUID userId) {
        Wallet wallet = walletService.getCurrentWallet(userId);
        return new ApiResponse<>(HttpStatus.OK.value()
                , "Success"
                , new WalletResponse(wallet.getId()
                , wallet.getBalance()
                , wallet.getCurrency()
                , wallet.getStatus()
                , wallet.getCreatedAt()
                , wallet.getUpdatedAt()));
    }
}
