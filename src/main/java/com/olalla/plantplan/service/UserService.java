package com.olalla.plantplan.service;

import com.olalla.plantplan.dto.UserResponse;
import com.olalla.plantplan.dto.UserUpdateRequest;
import com.olalla.plantplan.entity.User;
import com.olalla.plantplan.exception.ForbiddenException;
import com.olalla.plantplan.exception.ResourceNotFoundException;
import com.olalla.plantplan.repository.ReminderRepository;
import com.olalla.plantplan.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ReminderRepository reminderRepository;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       ReminderRepository reminderRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.reminderRepository = reminderRepository;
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
        User user = findOwnedEntity(userId, id);

        if (userRepository.existsByEmailAndIdNot(request.email(), id)) {
            throw new IllegalArgumentException("Ya existe un usuario con ese email");
        }

        user.setName(request.name());
        user.setEmail(request.email());
        user.setPassword(passwordEncoder.encode(request.password()));

        return toResponse(user);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        User user = userId.equals(id)
                ? userRepository.findLockedById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("No existe un usuario con id " + id))
                : findOwnedEntity(userId, id);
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
