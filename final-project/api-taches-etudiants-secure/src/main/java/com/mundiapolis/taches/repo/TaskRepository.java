package com.mundiapolis.taches.repo;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.mundiapolis.taches.model.Task;
import com.mundiapolis.taches.model.User;

public interface TaskRepository extends JpaRepository<Task, Long> {

    Page<Task> findByOwner(User owner, Pageable pageable);

    List<Task> findByOwner(User owner);

    List<Task> findByOwnerAndTitleContainingIgnoreCase(User owner, String title);

    List<Task> findByTitleContainingIgnoreCase(String title);

    void deleteByOwner(User owner);
}
