package com.example.finwalletapplication.user.controller;

import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.user.dto.CurrentUserResponse;
import com.example.finwalletapplication.user.dto.RegisterUserRequest;
import com.example.finwalletapplication.user.dto.UserResponse;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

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
        User user = userService.register(request.getEmail(), request.getPhoneNumber(), request.getPassword());
        UserResponse userResponse = new UserResponse(user.getId(), user.getEmail(), user.getPhoneNumber(), user.getCreatedAt());
        return new ApiResponse<>(HttpStatus.CREATED.value(), "Đăng ký thành công.", userResponse);
    }

    @GetMapping("/me")
    public ApiResponse<CurrentUserResponse> getCurrentUser(
            @AuthenticationPrincipal UUID userId) {
        User user = userService.getCurrentUser(userId);
        CurrentUserResponse currentUserResponse = new CurrentUserResponse(user.getId()
                , user.getEmail()
                , user.getPhoneNumber()
                , user.getRole()
                , user.getStatus()
                , user.getCreatedAt()
        );
        return new ApiResponse<>(HttpStatus.OK.value(), "Success", currentUserResponse);
    }
}
