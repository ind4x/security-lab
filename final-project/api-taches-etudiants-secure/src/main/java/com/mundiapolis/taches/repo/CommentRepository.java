package com.mundiapolis.taches.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mundiapolis.taches.model.Comment;
import com.mundiapolis.taches.model.Task;
import com.mundiapolis.taches.model.User;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    List<Comment> findByTask(Task task);

    void deleteByTask(Task task);

    void deleteByAuthor(User author);
}
