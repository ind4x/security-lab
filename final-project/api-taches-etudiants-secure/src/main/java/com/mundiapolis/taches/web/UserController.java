package com.mundiapolis.taches.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mundiapolis.taches.dto.UserResponse;
import com.mundiapolis.taches.model.Task;
import com.mundiapolis.taches.model.User;
import com.mundiapolis.taches.repo.CommentRepository;
import com.mundiapolis.taches.repo.TaskRepository;
import com.mundiapolis.taches.repo.UserRepository;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final CommentRepository commentRepository;

    public UserController(
            UserRepository userRepository,
            TaskRepository taskRepository,
            CommentRepository commentRepository) {
        this.userRepository = userRepository;
        this.taskRepository = taskRepository;
        this.commentRepository = commentRepository;
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getOne(Authentication authentication, @PathVariable Long id) {
        User currentUser = (User) authentication.getPrincipal();
        if (!"ADMIN".equals(currentUser.getRole()) && !currentUser.getId().equals(id)) {
            log.warn("AUDIT USER_PROFILE_DENIED targetId={} requesterId={}", id, currentUser.getId());
            return ResponseEntity.status(403).body(Map.of("error", "acces refuse"));
        }

        Optional<User> user = userRepository.findById(id);
        if (user.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(UserResponse.from(user.get()));
    }

    /**
     * Droit a l'effacement RGPD (Article 17) : supprime le compte et toutes les donnees associees.
     */
    @DeleteMapping("/me")
    @Transactional
    public ResponseEntity<?> deleteOwnAccount(Authentication authentication) {
        User currentUser = (User) authentication.getPrincipal();
        if ("ADMIN".equals(currentUser.getRole()) && userRepository.findByRole("ADMIN").size() <= 1) {
            log.warn("AUDIT RGPD_LAST_ADMIN_DELETE_BLOCKED userId={}", currentUser.getId());
            return ResponseEntity.badRequest().body(Map.of("error", "impossible de supprimer le dernier compte administrateur"));
        }
        commentRepository.deleteByAuthor(currentUser);
        List<Task> ownTasks = taskRepository.findByOwner(currentUser);
        for (Task task : ownTasks) {
            commentRepository.deleteByTask(task);
        }
        taskRepository.deleteByOwner(currentUser);
        userRepository.deleteById(currentUser.getId());
        log.info("AUDIT RGPD_ACCOUNT_ERASED userId={}", currentUser.getId());
        return ResponseEntity.ok(Map.of("message", "compte et donnees personnelles supprimes"));
    }
}
