package com.mundiapolis.taches.dto;

import com.mundiapolis.taches.model.Comment;

public record CommentResponse(
        Long id,
        String content,
        Long taskId,
        Long authorId,
        String authorUsername
) {
    public static CommentResponse from(Comment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getContent(),
                comment.getTask().getId(),
                comment.getAuthor().getId(),
                comment.getAuthor().getUsername()
        );
    }
}
