package com.olalla.plantplan.service;

import com.olalla.plantplan.dto.EmailChangeRequest;
import com.olalla.plantplan.dto.PasswordChangeRequest;
import com.olalla.plantplan.dto.UserResponse;
import com.olalla.plantplan.dto.UserUpdateRequest;
import com.olalla.plantplan.entity.PendingEmailChange;
import com.olalla.plantplan.entity.User;
import com.olalla.plantplan.exception.ForbiddenException;
import com.olalla.plantplan.exception.ResourceNotFoundException;
import com.olalla.plantplan.repository.ReminderRepository;
import com.olalla.plantplan.repository.UserRepository;
import com.olalla.plantplan.security.PasswordPolicy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

@Service
public class UserService {
    private static final SecureRandom TOKEN_RANDOM = new SecureRandom();
    private static final Duration EMAIL_CHANGE_LIFETIME = Duration.ofMinutes(30);
    private static final Duration EMAIL_CHANGE_RETRY = Duration.ofMinutes(1);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ReminderRepository reminderRepository;
    private final EmailChangeMail emailChangeMail;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       ReminderRepository reminderRepository, EmailChangeMail emailChangeMail) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.reminderRepository = reminderRepository;
        this.emailChangeMail = emailChangeMail;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> findAll() {
        return userRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResponse findById(Long userId, Long id) {
        return toResponse(findOwnedEntity(userId, id));
    }

    @Transactional
    public UserResponse update(Long userId, Long id, UserUpdateRequest request) {
        User user = userId.equals(id) ? findLockedEntity(id) : findOwnedEntity(userId, id);

        if (!user.getEmail().equals(request.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El cambio de correo necesita confirmacion");
        }

        if (request.password() != null) {
            replacePassword(user, request.currentPassword(), request.password());
        }
        user.setName(request.name().strip());

        return toResponse(user);
    }

    @Transactional
    public UserResponse changeName(Long userId, String name) {
        User user = findLockedEntity(userId);
        user.setName(name.strip());
        return toResponse(user);
    }

    @Transactional
    public void requestEmailChange(Long userId, EmailChangeRequest request) {
        User user = findLockedEntity(userId);
        String newEmail = request.email();
        if (user.getEmail().equalsIgnoreCase(newEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica un correo distinto al actual");
        }

        Instant now = Instant.now();
        PendingEmailChange previous = user.getPendingEmailChange();
        if (previous != null && previous.getExpiresAt().minus(EMAIL_CHANGE_LIFETIME).plus(EMAIL_CHANGE_RETRY).isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Espera antes de solicitar otra confirmacion");
        }
        requireAvailableEmail(newEmail, userId);

        byte[] random = new byte[32];
        TOKEN_RANDOM.nextBytes(random);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        user.setPendingEmailChange(new PendingEmailChange(newEmail, emailChangeDigest(token), now.plus(EMAIL_CHANGE_LIFETIME)));
        emailChangeMail.sendConfirmation(user.getEmail(), newEmail, token, request.language());
    }

    @Transactional
    public Long confirmEmailChange(String token) {
        String digest = emailChangeDigest(token);
        Long id = userRepository.findIdByEmailChangeDigest(digest).orElseThrow(this::invalidEmailChange);
        User user = userRepository.findLockedById(id).orElseThrow(this::invalidEmailChange);
        PendingEmailChange change = user.getPendingEmailChange();
        if (change == null || !digest.equals(change.getDigest()) || !change.getExpiresAt().isAfter(Instant.now())) {
            throw invalidEmailChange();
        }

        requireAvailableEmail(change.getEmail(), id);
        user.setEmail(change.getEmail());
        user.setPendingEmailChange(null);
        user.invalidateSessions();
        try {
            userRepository.flush();
        } catch (DataIntegrityViolationException failure) {
            throw emailUnavailable();
        }
        return id;
    }

    private void requireAvailableEmail(String email, Long id) {
        if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw emailUnavailable();
        }
    }

    private ResponseStatusException emailUnavailable() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Ese correo no esta disponible");
    }

    private ResponseStatusException invalidEmailChange() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "La confirmacion no es valida o ha caducado");
    }

    private String emailChangeDigest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required", failure);
        }
    }

    @Transactional
    public void changePassword(Long userId, PasswordChangeRequest request) {
        replacePassword(findLockedEntity(userId), request.currentPassword(), request.newPassword());
    }

    private void replacePassword(User user, String currentPassword, String newPassword) {
        verifyCurrentPassword(user, currentPassword);
        PasswordPolicy.validateNewPassword(newPassword);
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setPendingEmailChange(null);
        user.invalidateSessions();
    }

    private void verifyCurrentPassword(User user, String currentPassword) {
        if (currentPassword == null || currentPassword.isBlank()
                || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new ForbiddenException("La contrasena actual es incorrecta");
        }
    }

    @Transactional
    public void delete(Long userId, Long id, String currentPassword) {
        User user = userId.equals(id)
                ? findLockedEntity(id)
                : findOwnedEntity(userId, id);
        verifyCurrentPassword(user, currentPassword);
        reminderRepository.deleteForAccount(id);
        userRepository.delete(user);
    }

    private User findOwnedEntity(Long userId, Long id) {
        User user = findEntityById(id);

        if (!user.getId().equals(userId)) {
            throw new ForbiddenException("No puedes acceder al usuario con id " + id);
        }

        return user;
    }

    private User findLockedEntity(Long id) {
        return userRepository.findLockedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("No existe un usuario con id " + id));
    }

    private User findEntityById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("No existe un usuario con id " + id));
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
