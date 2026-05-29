package com.abc.demo.controller;

import com.abc.demo.dto.CustomerDto;
import com.abc.demo.repository.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final CustomerRepository customerRepository;

    public UserController(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @GetMapping
    public ResponseEntity<List<CustomerDto>> getAllUsers() {
        log.info("REQUEST RECEIVED | GET /api/users");

        List<CustomerDto> users = customerRepository.findAll();
        log.debug("Scanning user store — total records: {}", users.size());

        if (users.isEmpty()) {
            log.warn("User store is empty — no records to return");
            return ResponseEntity.ok(List.of());
        }

        log.debug("Preparing response with {} user(s): {}", users.size(), users);
        log.info("RESPONSE | GET /api/users | {} user(s) returned", users.size());
        return ResponseEntity.ok(users);
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerDto> getUserById(@PathVariable Long id) {
        log.info("REQUEST RECEIVED | GET /api/users/{}", id);
        log.debug("Validating path variable — id: {}", id);

        if (id <= 0) {
            log.warn("VALIDATION FAILED | GET /api/users/{} | Reason: id must be a positive number", id);
            return ResponseEntity.badRequest().build();
        }

        log.debug("Searching user store for id: {}", id);

        return customerRepository.findById(id)
                .map(user -> {
                    log.debug("User record found: id={}, name={}, email={}, role={}, accountNumber={}, cardNumber={}, expirationDate={}",
                            user.getId(), user.getName(), user.getEmail(), user.getRole(),
                            user.getAccountNumber(), user.getCardNumber(), user.getExpirationDate());
                    log.info("RESPONSE | GET /api/users/{} | id={}, name={}, email={}, role={}, accountNumber={}, cardNumber={}, expirationDate={}",
                            id, user.getId(), user.getName(), user.getEmail(), user.getRole(),
                            user.getAccountNumber(), user.getCardNumber(), user.getExpirationDate());
                    return ResponseEntity.ok(user);
                })
                .orElseGet(() -> {
                    log.warn("NOT FOUND | GET /api/users/{} | No user exists with this id", id);
                    return ResponseEntity.notFound().build();
                });
    }

    @PostMapping
    public ResponseEntity<CustomerDto> createUser(@RequestBody CustomerDto body) {
        log.info("REQUEST RECEIVED | POST /api/users | name={}, email={}, role={}, accountNumber={}, cardNumber={}, expirationDate={}",
                body.getName(), body.getEmail(), body.getRole(),
                body.getAccountNumber(), body.getCardNumber(), body.getExpirationDate());
        log.debug("Validating request body fields");

        if (body.getName() == null || body.getName().isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'name' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        if (body.getEmail() == null || body.getEmail().isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'email' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        if (!body.getEmail().contains("@")) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'email' value '{}' is not a valid email address", body.getEmail());
            return ResponseEntity.badRequest().build();
        }

        if (body.getAccountNumber() == null || body.getAccountNumber().isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'accountNumber' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        if (body.getCardNumber() == null || body.getCardNumber().isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'cardNumber' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        if (body.getExpirationDate() == null || body.getExpirationDate().isBlank()) {
            log.warn("VALIDATION FAILED | POST /api/users | Reason: 'expirationDate' field is missing or blank");
            return ResponseEntity.badRequest().build();
        }

        long newId = customerRepository.count() + 1L;
        log.debug("Assigning new user id: {}", newId);

        String role = (body.getRole() != null && !body.getRole().isBlank()) ? body.getRole() : "USER";
        CustomerDto created = new CustomerDto(newId, body.getName(), body.getEmail(), role,
                body.getAccountNumber(), body.getCardNumber(), body.getExpirationDate());

        log.info("USER CREATED | POST /api/users | id={}, name={}, email={}, accountNumber={}, cardNumber={}, expirationDate={}, role={}",
                newId, created.getName(), created.getEmail(), created.getAccountNumber(),
                created.getCardNumber(), created.getExpirationDate(), created.getRole());

        return ResponseEntity.status(201).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<CustomerDto> updateUser(@PathVariable Long id, @RequestBody CustomerDto body) {
        log.info("REQUEST RECEIVED | PUT /api/users/{} | name={}, email={}, role={}, accountNumber={}, cardNumber={}, expirationDate={}",
                id, body.getName(), body.getEmail(), body.getRole(),
                body.getAccountNumber(), body.getCardNumber(), body.getExpirationDate());
        log.debug("Validating path variable — id: {}", id);

        if (id <= 0) {
            log.warn("VALIDATION FAILED | PUT /api/users/{} | Reason: id must be a positive number", id);
            return ResponseEntity.badRequest().build();
        }

        if (!customerRepository.existsById(id)) {
            log.warn("NOT FOUND | PUT /api/users/{} | Cannot update — user does not exist", id);
            return ResponseEntity.notFound().build();
        }

        String newName           = body.getName()           != null ? body.getName()           : "Unknown";
        String newEmail          = body.getEmail()          != null ? body.getEmail()          : "unknown@example.com";
        String newRole           = body.getRole()           != null ? body.getRole()           : "USER";
        String newAccountNumber  = body.getAccountNumber()  != null ? body.getAccountNumber()  : "0000000000000000";
        String newCardNumber     = body.getCardNumber()     != null ? body.getCardNumber()     : "0000000000000000";
        String newExpirationDate = body.getExpirationDate() != null ? body.getExpirationDate() : "00/00";

        log.debug("Applying update — name: {}, email: {}, accountNumber: {}, cardNumber: {}, expirationDate: {}, role: {}",
                newName, newEmail, newAccountNumber, newCardNumber, newExpirationDate, newRole);

        CustomerDto updated = new CustomerDto(id, newName, newEmail, newRole,
                newAccountNumber, newCardNumber, newExpirationDate);

        log.info("USER UPDATED | PUT /api/users/{} | name={}, email={}, accountNumber={}, cardNumber={}, expirationDate={}, role={}",
                id, newName, newEmail, newAccountNumber, newCardNumber, newExpirationDate, newRole);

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

        CustomerDto target = customerRepository.findById(id).orElse(null);

        if (target == null) {
            log.warn("NOT FOUND | DELETE /api/users/{} | No user with this id to delete", id);
            return ResponseEntity.notFound().build();
        }

        log.debug("User id {} found — id={}, name={}, email={}, role={}, accountNumber={}, cardNumber={}, expirationDate={} — proceeding with deletion",
                id, target.getId(), target.getName(), target.getEmail(), target.getRole(),
                target.getAccountNumber(), target.getCardNumber(), target.getExpirationDate());
        log.info("USER DELETED | DELETE /api/users/{} | id={}, name={}, email={}, role={}, accountNumber={}, cardNumber={}, expirationDate={} | Operation successful",
                id, target.getId(), target.getName(), target.getEmail(), target.getRole(),
                target.getAccountNumber(), target.getCardNumber(), target.getExpirationDate());

        return ResponseEntity.noContent().build();
    }
}
