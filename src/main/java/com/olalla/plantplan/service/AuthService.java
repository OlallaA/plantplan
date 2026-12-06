package com.olalla.plantplan.service;

import com.olalla.plantplan.dto.LoginRequest;
import com.olalla.plantplan.dto.LoginResponse;
import com.olalla.plantplan.dto.RegisterRequest;
import com.olalla.plantplan.dto.UserResponse;
import com.olalla.plantplan.entity.RevokedSession;
import com.olalla.plantplan.entity.User;
import com.olalla.plantplan.repository.RevokedSessionRepository;
import com.olalla.plantplan.repository.UserRepository;
import com.olalla.plantplan.security.JwtService;
import com.olalla.plantplan.security.PasswordPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RevokedSessionRepository revokedSessions;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RevokedSessionRepository revokedSessions
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.revokedSessions = revokedSessions;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        PasswordPolicy.validateNewPassword(request.password());
        if (userRepository.existsByEmail(request.email())) {
            throw new IllegalArgumentException("Ya existe un usuario con ese email");
        }

        User user = new User(request.name(), request.email(), passwordEncoder.encode(request.password()));
        User savedUser = userRepository.save(user);

        return toResponse(savedUser);
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new IllegalArgumentException("Credenciales invalidas"));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new IllegalArgumentException("Credenciales invalidas");
        }

        String token = jwtService.generateToken(user.getId(), user.getRole(), user.getCredentialVersion());

        return new LoginResponse(token, toResponse(user));
    }

    @Transactional
    public void logout(JwtService.SessionClaims session) {
        if (!session.expiresAt().isAfter(Instant.now()) || userRepository.findLockedById(session.userId()).isEmpty()) return;
        revokedSessions.save(new RevokedSession(session.fingerprint(), session.expiresAt()));
    }

    @Scheduled(fixedDelay = 3600000, initialDelay = 3600000)
    @Transactional
    public void cleanUpExpiredSessions() {
        revokedSessions.deleteExpired(Instant.now());
    }

    private UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole()
        );
    }
}
