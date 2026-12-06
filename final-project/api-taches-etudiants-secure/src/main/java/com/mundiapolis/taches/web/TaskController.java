package com.mundiapolis.taches.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import com.mundiapolis.taches.dto.TaskRequest;
import com.mundiapolis.taches.dto.TaskResponse;
import com.mundiapolis.taches.model.Task;
import com.mundiapolis.taches.model.User;
import com.mundiapolis.taches.repo.CommentRepository;
import com.mundiapolis.taches.repo.TaskRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private static final Logger log = LoggerFactory.getLogger(TaskController.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final TaskRepository taskRepository;
    private final CommentRepository commentRepository;

    public TaskController(TaskRepository taskRepository, CommentRepository commentRepository) {
        this.taskRepository = taskRepository;
        this.commentRepository = commentRepository;
    }

    @GetMapping
    public ResponseEntity<List<TaskResponse>> list(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        User currentUser = (User) authentication.getPrincipal();
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        List<TaskResponse> tasks = taskRepository
                .findByOwner(currentUser, PageRequest.of(safePage, safeSize))
                .stream()
                .map(TaskResponse::from)
                .toList();
        return ResponseEntity.ok(tasks);
    }

    @PostMapping
    public ResponseEntity<TaskResponse> create(
            Authentication authentication,
            @Valid @RequestBody TaskRequest request) {

        User currentUser = (User) authentication.getPrincipal();
        String safeTitle = HtmlUtils.htmlEscape(request.title().trim());
        String safeDescription = request.description() == null ? "" : HtmlUtils.htmlEscape(request.description().trim());

        Task task = new Task(safeTitle, safeDescription, currentUser);
        taskRepository.save(task);
        log.info("AUDIT TASK_CREATE taskId={} ownerId={}", task.getId(), currentUser.getId());
        return ResponseEntity.ok(TaskResponse.from(task));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getOne(Authentication authentication, @PathVariable Long id) {
        User currentUser = (User) authentication.getPrincipal();
        Optional<Task> taskOpt = taskRepository.findById(id);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Task task = taskOpt.get();
        if (!canAccess(currentUser, task)) {
            log.warn("AUDIT TASK_ACCESS_DENIED taskId={} requesterId={}", id, currentUser.getId());
            return ResponseEntity.status(403).body(Map.of("error", "acces refuse"));
        }
        return ResponseEntity.ok(TaskResponse.from(task));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<?> delete(Authentication authentication, @PathVariable Long id) {
        User currentUser = (User) authentication.getPrincipal();
        Optional<Task> taskOpt = taskRepository.findById(id);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Task task = taskOpt.get();
        if (!canAccess(currentUser, task)) {
            log.warn("AUDIT TASK_DELETE_DENIED taskId={} requesterId={}", id, currentUser.getId());
            return ResponseEntity.status(403).body(Map.of("error", "acces refuse"));
        }
        commentRepository.deleteByTask(task);
        taskRepository.delete(task);
        log.info("AUDIT TASK_DELETE taskId={} actorId={}", id, currentUser.getId());
        return ResponseEntity.ok(Map.of("message", "tache supprimee"));
    }

    @GetMapping("/search")
    public ResponseEntity<List<TaskResponse>> search(
            Authentication authentication,
            @RequestParam String title) {

        User currentUser = (User) authentication.getPrincipal();
        String escapedTitle = HtmlUtils.htmlEscape(title);
        List<Task> results = isAdmin(currentUser)
                ? taskRepository.findByTitleContainingIgnoreCase(escapedTitle)
                : taskRepository.findByOwnerAndTitleContainingIgnoreCase(currentUser, escapedTitle);

        return ResponseEntity.ok(results.stream().map(TaskResponse::from).toList());
    }

    private boolean canAccess(User user, Task task) {
        return isAdmin(user) || task.getOwner().getId().equals(user.getId());
    }

    private boolean isAdmin(User user) {
        return "ADMIN".equals(user.getRole());
    }
}
