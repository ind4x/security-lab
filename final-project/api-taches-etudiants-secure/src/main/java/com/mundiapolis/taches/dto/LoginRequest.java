package com.mundiapolis.taches.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "username requis")
        String username,

        @NotBlank(message = "mot de passe requis")
        @Size(max = 72, message = "mot de passe de 72 caracteres maximum")
        String password
) {
}
