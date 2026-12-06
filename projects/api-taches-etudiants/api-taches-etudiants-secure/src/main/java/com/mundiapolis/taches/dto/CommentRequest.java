package com.mundiapolis.taches.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CommentRequest(
        @NotBlank(message = "contenu requis")
        @Size(max = 1000, message = "commentaire limite a 1000 caracteres")
        String content
) {
}
