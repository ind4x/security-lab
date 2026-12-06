package com.mundiapolis.taches.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import com.mundiapolis.taches.dto.CommentRequest;
import com.mundiapolis.taches.dto.CommentResponse;
import com.mundiapolis.taches.model.Comment;
import com.mundiapolis.taches.model.Task;
import com.mundiapolis.taches.model.User;
import com.mundiapolis.taches.repo.CommentRepository;
import com.mundiapolis.taches.repo.TaskRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tasks/{id}/comments")
public class CommentController {

    private static final Logger log = LoggerFactory.getLogger(CommentController.class);

    private final CommentRepository commentRepository;
    private final TaskRepository taskRepository;

    public CommentController(CommentRepository commentRepository, TaskRepository taskRepository) {
        this.commentRepository = commentRepository;
        this.taskRepository = taskRepository;
    }

    @GetMapping
    public ResponseEntity<?> list(Authentication authentication, @PathVariable Long id) {
        User currentUser = (User) authentication.getPrincipal();
        Optional<Task> taskOpt = taskRepository.findById(id);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Task task = taskOpt.get();
        if (!canAccess(currentUser, task)) {
            log.warn("AUDIT COMMENT_ACCESS_DENIED taskId={} requesterId={}", id, currentUser.getId());
            return ResponseEntity.status(403).body(Map.of("error", "acces refuse"));
        }
        List<CommentResponse> comments = commentRepository.findByTask(task)
                .stream()
                .map(CommentResponse::from)
                .toList();
        return ResponseEntity.ok(comments);
    }

    @PostMapping
    public ResponseEntity<?> add(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody CommentRequest request) {

        User currentUser = (User) authentication.getPrincipal();
        Optional<Task> taskOpt = taskRepository.findById(id);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Task task = taskOpt.get();
        if (!canAccess(currentUser, task)) {
            log.warn("AUDIT COMMENT_ACCESS_DENIED taskId={} requesterId={}", id, currentUser.getId());
            return ResponseEntity.status(403).body(Map.of("error", "acces refuse"));
        }

        String escapedContent = HtmlUtils.htmlEscape(request.content().trim());
        Comment comment = new Comment(escapedContent, task, currentUser);
        commentRepository.save(comment);
        log.info("AUDIT COMMENT_CREATE commentId={} taskId={} authorId={}", comment.getId(), task.getId(), currentUser.getId());
        return ResponseEntity.ok(CommentResponse.from(comment));
    }

    private boolean canAccess(User user, Task task) {
        return "ADMIN".equals(user.getRole()) || task.getOwner().getId().equals(user.getId());
    }
}
