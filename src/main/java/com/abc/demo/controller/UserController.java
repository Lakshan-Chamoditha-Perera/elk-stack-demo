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

    // Simulated in-memory user store for demo purposes
    private static final List<Map<String, Object>> USER_DB = List.of(
            Map.of("id", 1L, "name", "Alice",   "email", "alice@example.com",   "role", "ADMIN"),
            Map.of("id", 2L, "name", "Bob",     "email", "bob@example.com",     "role", "USER"),
            Map.of("id", 3L, "name", "Charlie", "email", "charlie@example.com", "role", "USER")
    );

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> getAllUsers() {
        log.info("REQUEST RECEIVED | GET /api/users");
        log.debug("Scanning user store — total records: {}", USER_DB.size());

        if (USER_DB.isEmpty()) {
            log.warn("User store is empty — no records to return");
            return ResponseEntity.ok(List.of());
        }

        log.debug("Preparing response with {} user(s)", USER_DB.size());
        log.info("RESPONSE | GET /api/users | {} user(s) returned", USER_DB.size());
        return ResponseEntity.ok(USER_DB);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> getUserById(@PathVariable Long id) {
        log.info("REQUEST RECEIVED | GET /api/users/{}", id);
        log.debug("Validating path variable — id: {}", id);

        if (id <= 0) {
            log.warn("VALIDATION FAILED | GET /api/users/{} | Reason: id must be a positive number", id);
            return ResponseEntity.badRequest().build();
        }

        log.debug("Searching user store for id: {}", id);

        return USER_DB.stream()
                .filter(u -> u.get("id").equals(id))
                .findFirst()
                .map(user -> {
                    log.debug("User record found: {}", user);
                    log.info("RESPONSE | GET /api/users/{} | User: name={}, role={}", id, user.get("name"), user.get("role"));
                    return ResponseEntity.ok(user);
                })
                .orElseGet(() -> {
                    log.warn("NOT FOUND | GET /api/users/{} | No user exists with this id", id);
                    return ResponseEntity.notFound().build();
                });
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> createUser(@RequestBody Map<String, String> body) {
        log.info("REQUEST RECEIVED | POST /api/users | Payload: {}", body);
        log.debug("Validating request body fields: {}", body.keySet());

        String name  = body.get("name");
        String email = body.get("email");
        String role  = body.getOrDefault("role", "USER");

        if (name == null || name.isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'name' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        if (email == null || email.isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'email' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        if (!email.contains("@")) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'email' value '{}' is not a valid email address", email);
            return ResponseEntity.badRequest().build();
        }

        long newId = USER_DB.size() + 1L;
        log.debug("Assigning new user id: {}", newId);

        Map<String, Object> created = Map.of("id", newId, "name", name, "email", email, "role", role);
        log.info("USER CREATED | POST /api/users | id={}, name={}, email={}, role={}", newId, name, email, role);

        return ResponseEntity.status(201).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> updateUser(@PathVariable Long id,
                                                          @RequestBody Map<String, String> body) {
        log.info("REQUEST RECEIVED | PUT /api/users/{} | Payload: {}", id, body);
        log.debug("Validating path variable — id: {}", id);

        if (id <= 0) {
            log.warn("VALIDATION FAILED | PUT /api/users/{} | Reason: id must be a positive number", id);
            return ResponseEntity.badRequest().build();
        }

        boolean exists = USER_DB.stream().anyMatch(u -> u.get("id").equals(id));

        if (!exists) {
            log.warn("NOT FOUND | PUT /api/users/{} | Cannot update — user does not exist", id);
            return ResponseEntity.notFound().build();
        }

        String newName  = body.getOrDefault("name",  "Unknown");
        String newEmail = body.getOrDefault("email", "unknown@example.com");
        String newRole  = body.getOrDefault("role",  "USER");

        log.debug("Applying update — name: {}, email: {}, role: {}", newName, newEmail, newRole);

        Map<String, Object> updated = Map.of("id", id, "name", newName, "email", newEmail, "role", newRole);
        log.info("USER UPDATED | PUT /api/users/{} | name={}, email={}, role={}", id, newName, newEmail, newRole);

        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        log.info("REQUEST RECEIVED | DELETE /api/users/{}", id);
        log.debug("Validating path variable — id: {}", id);

        if (id <= 0) {
            log.warn("VALIDATION FAILED | DELETE /api/users/{} | Reason: id must be a positive number", id);
            return ResponseEntity.badRequest().build();
        }

        boolean exists = USER_DB.stream().anyMatch(u -> u.get("id").equals(id));

        if (!exists) {
            log.warn("NOT FOUND | DELETE /api/users/{} | No user with this id to delete", id);
            return ResponseEntity.notFound().build();
        }

        log.debug("User id {} found — proceeding with deletion", id);
        log.info("USER DELETED | DELETE /api/users/{} | Operation successful", id);

        return ResponseEntity.noContent().build();
    }
}
