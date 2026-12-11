package com.example.finwalletapplication.auth.controller;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.auth.dto.LoginResponse;
import com.example.finwalletapplication.auth.service.AuthService;
import com.example.finwalletapplication.common.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest loginRequest) {
        LoginResponse loginResponse = authService.login(loginRequest);
        ApiResponse<LoginResponse> apiResponse = new ApiResponse<>(HttpStatus.OK.value(), "Đăng nhập thành công", loginResponse);
        return new ResponseEntity<>(apiResponse, HttpStatus.OK);
    }
}
