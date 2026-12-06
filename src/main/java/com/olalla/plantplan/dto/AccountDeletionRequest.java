package com.olalla.plantplan.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AccountDeletionRequest(@NotBlank @Size(max = 100) String currentPassword) {
}
