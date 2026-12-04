package com.example.finwalletapplication.user.controller;

import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.user.dto.RegisterUserRequest;
import com.example.finwalletapplication.user.dto.UserResponse;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserResponse> register(@Valid @RequestBody RegisterUserRequest request) {
        User user = userService.register(request.getEmail(), request.getPhoneNumber());
        UserResponse userResponse = new UserResponse(user.getId(), user.getEmail(), user.getPhoneNumber(), user.getCreatedAt());
        return new ApiResponse<>(HttpStatus.CREATED.value(), "Đăng ký thành công.", userResponse);
    }
}
