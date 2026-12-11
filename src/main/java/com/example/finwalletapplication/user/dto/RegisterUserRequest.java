package com.example.finwalletapplication.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RegisterUserRequest {
    @Email
    @NotBlank
    private String email;
    @NotBlank
    private String phoneNumber;
    @Size(min = 8, max = 72)
    @NotBlank
    private String password;
}
