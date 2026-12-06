package com.mundiapolis.taches.web;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mundiapolis.taches.dto.LoginRequest;
import com.mundiapolis.taches.dto.RegisterRequest;
import com.mundiapolis.taches.dto.UserResponse;
import com.mundiapolis.taches.model.User;
import com.mundiapolis.taches.repo.UserRepository;
import com.mundiapolis.taches.util.JwtUtil;
import com.mundiapolis.taches.util.PasswordUtil;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final String DUMMY_BCRYPT_HASH = PasswordUtil.hash("dummy-timing-protection-2026");

    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;

    public AuthController(UserRepository userRepository, JwtUtil jwtUtil) {
        this.userRepository = userRepository;
        this.jwtUtil = jwtUtil;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
        String cleanUsername = request.username().trim();
        if (userRepository.findByUsername(cleanUsername).isPresent()) {
            return ResponseEntity.badRequest().body(Map.of("error", "username deja pris"));
        }

        User user = new User(
                cleanUsername,
                PasswordUtil.hash(request.password()),
                request.email().trim(),
                "USER"
        );
        userRepository.save(user);
        log.info("AUDIT REGISTER userId={} username={}", user.getId(), user.getUsername());
        return ResponseEntity.ok(Map.of("message", "compte cree", "user", UserResponse.from(user)));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        String cleanUsername = request.username().trim();
        Optional<User> userOpt = userRepository.findByUsername(cleanUsername);
        String storedHash = userOpt.map(User::getPassword).orElse(DUMMY_BCRYPT_HASH);
        boolean passwordMatches = PasswordUtil.check(request.password(), storedHash);

        if (userOpt.isPresent() && passwordMatches) {
            User user = userOpt.get();
            String token = jwtUtil.generateToken(user);
            log.info("AUDIT LOGIN_SUCCESS userId={} username={}", user.getId(), user.getUsername());

            Map<String, Object> response = new HashMap<>();
            response.put("token", token);
            response.put("user", UserResponse.from(user));
            return ResponseEntity.ok(response);
        }

        String safeLogUsername = cleanUsername.replace("\r", "").replace("\n", "");
        log.warn("AUDIT LOGIN_FAILURE username={}", safeLogUsername);
        return ResponseEntity.status(401).body(Map.of("error", "identifiants incorrects"));
    }
}
