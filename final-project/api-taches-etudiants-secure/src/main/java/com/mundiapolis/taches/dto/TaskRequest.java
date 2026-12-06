package com.mundiapolis.taches.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TaskRequest(
        @NotBlank(message = "titre requis")
        @Size(max = 150, message = "titre limite a 150 caracteres")
        String title,

        @Size(max = 2000, message = "description limitee a 2000 caracteres")
        String description
) {
}
