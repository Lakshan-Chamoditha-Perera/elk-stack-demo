package com.abc.demo.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    @GetMapping
    public ResponseEntity<List<String>> getAllUsers() {
        log.info("GET /api/users - Fetching all users");
        List<String> users = List.of("Alice", "Bob", "Charlie");
        log.debug("Returning {} users", users.size());
        return ResponseEntity.ok(users);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> getUserById(@PathVariable Long id) {
        log.info("GET /api/users/{} - Fetching user by id", id);

        if (id <= 0) {
            log.warn("Invalid user id received: {}", id);
            return ResponseEntity.badRequest().build();
        }

        Map<String, Object> user = Map.of("id", id, "name", "Alice", "email", "alice@example.com");
        log.debug("Found user: {}", user);
        return ResponseEntity.ok(user);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> createUser(@RequestBody Map<String, String> body) {
        log.info("POST /api/users - Creating new user with payload: {}", body);

        String name = body.get("name");
        if (name == null || name.isBlank()) {
            log.warn("Create user failed - missing 'name' field in request body");
            return ResponseEntity.badRequest().build();
        }

        Map<String, Object> created = Map.of("id", 99, "name", name);
        log.info("User created successfully: {}", created);
        return ResponseEntity.status(201).body(created);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        log.info("DELETE /api/users/{} - Deleting user", id);

        if (id <= 0) {
            log.warn("Delete failed - invalid id: {}", id);
            return ResponseEntity.badRequest().build();
        }

        log.info("User {} deleted successfully", id);
        return ResponseEntity.noContent().build();
    }
}
