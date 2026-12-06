package com.olalla.plantplan.controller;

import com.olalla.plantplan.dto.LoginRequest;
import com.olalla.plantplan.dto.LoginResponse;
import com.olalla.plantplan.dto.RegisterRequest;
import com.olalla.plantplan.dto.UserResponse;
import com.olalla.plantplan.security.AuthenticatedUser;
import com.olalla.plantplan.security.LoginAttempts;
import com.olalla.plantplan.security.LoginClientAddress;
import com.olalla.plantplan.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final LoginAttempts loginAttempts;
    private final LoginClientAddress loginClientAddress;

    public AuthController(AuthService authService, LoginAttempts loginAttempts, LoginClientAddress loginClientAddress) {
        this.authService = authService;
        this.loginAttempts = loginAttempts;
        this.loginClientAddress = loginClientAddress;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        loginAttempts.record(loginClientAddress.resolve(httpRequest), request.email());
        return authService.login(request);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal AuthenticatedUser user) {
        authService.logout(user.session());
    }
}
