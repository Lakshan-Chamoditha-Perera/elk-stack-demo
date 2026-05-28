package com.abc.demo.repository;

import com.abc.demo.dto.CustomerDto;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class CustomerRepository {

    private static final List<CustomerDto> STORE = List.of(
            new CustomerDto(1L, "Alice",   "alice@example.com",   "ADMIN", "4001123456789010", "4111111111111001", "12/28"),
            new CustomerDto(2L, "Bob",     "bob@example.com",     "USER",  "4001234567890120", "4111111111112002", "06/27"),
            new CustomerDto(3L, "Charlie", "charlie@example.com", "USER",  "4001345678901230", "4111111111113003", "09/26")
    );

    public List<CustomerDto> findAll() {
        return STORE;
    }

    public Optional<CustomerDto> findById(Long id) {
        return STORE.stream().filter(c -> c.getId().equals(id)).findFirst();
    }

    public boolean existsById(Long id) {
        return STORE.stream().anyMatch(c -> c.getId().equals(id));
    }

    public long count() {
        return STORE.size();
    }
}
