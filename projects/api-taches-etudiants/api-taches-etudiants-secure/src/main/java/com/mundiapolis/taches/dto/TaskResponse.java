package com.mundiapolis.taches.dto;

import com.mundiapolis.taches.model.Task;

public record TaskResponse(
        Long id,
        String title,
        String description,
        boolean done,
        Long ownerId,
        String ownerUsername
) {
    public static TaskResponse from(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getTitle(),
                task.getDescription(),
                task.isDone(),
                task.getOwner().getId(),
                task.getOwner().getUsername()
        );
    }
}
