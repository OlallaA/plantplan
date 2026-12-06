package com.olalla.plantplan.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(
        @NotBlank @Size(max = 100) String currentPassword,
        @NotBlank @Size(max = 72) String newPassword
) {
}
