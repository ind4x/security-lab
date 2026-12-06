package com.mundiapolis.taches.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.mundiapolis.taches.model.Comment;
import com.mundiapolis.taches.model.Task;
import com.mundiapolis.taches.model.User;
import com.mundiapolis.taches.repo.CommentRepository;
import com.mundiapolis.taches.repo.TaskRepository;
import com.mundiapolis.taches.repo.UserRepository;
import com.mundiapolis.taches.util.PasswordUtil;

/**
 * Initialise les donnees de demonstration avec des empreintes BCrypt salees (remplace les hash MD5 de data.sql).
 * Actif uniquement sous les profils dev et test, avec mots de passe externalises.
 */
@Configuration
@Profile({"dev", "test"})
public class DataInitializer {

    @Value("${app.seed.alice-password}")
    private String alicePassword;

    @Value("${app.seed.bob-password}")
    private String bobPassword;

    @Value("${app.seed.admin-password}")
    private String adminPassword;

    @Bean
    CommandLineRunner seedData(
            UserRepository userRepository,
            TaskRepository taskRepository,
            CommentRepository commentRepository) {
        return args -> {
            if (userRepository.count() > 0) {
                return;
            }
            User alice = userRepository.save(new User("alice", PasswordUtil.hash(alicePassword), "alice@mundiapolis.ma", "USER"));
            User bob = userRepository.save(new User("bob", PasswordUtil.hash(bobPassword), "bob@mundiapolis.ma", "USER"));
            User admin = userRepository.save(new User("admin", PasswordUtil.hash(adminPassword), "admin@mundiapolis.ma", "ADMIN"));

            Task t1 = taskRepository.save(new Task("Preparer le TP1", "Rendre le rapport avant vendredi", alice));
            Task t2 = taskRepository.save(new Task("Reviser le chapitre JWT", "Slides du cours + demo", alice));
            taskRepository.save(new Task("Courses", "Lait, pain, cafe", bob));
            Task t4 = taskRepository.save(new Task("Valider les maquettes", "Reunion avec le client jeudi", admin));

            commentRepository.save(new Comment("Pensez a citer vos sources dans le rapport.", t1, admin));
            commentRepository.save(new Comment("J ai presque fini ma partie.", t1, alice));
            commentRepository.save(new Comment("Attention deadline stricte pour ce rendu.", t2, alice));
            commentRepository.save(new Comment("On fait ca mardi plutot ?", t4, admin));
        };
    }
}
