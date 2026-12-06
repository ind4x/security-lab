package com.mundiapolis.taches.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "username requis")
        @Size(min = 3, max = 50, message = "username entre 3 et 50 caracteres")
        @Pattern(regexp = "^[a-zA-Z0-9._-]{3,50}$", message = "caracteres autorises: lettres, chiffres, ., _, -")
        String username,

        @NotBlank(message = "mot de passe requis")
        @Size(min = 8, max = 72, message = "mot de passe entre 8 et 72 caracteres")
        String password,

        @NotBlank(message = "email requis")
        @Email(message = "format email invalide")
        @Size(max = 120)
        String email
) {
}
