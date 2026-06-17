package com.abc.demo.repository;

import com.abc.demo.dto.CustomerDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CustomerRepositoryTest {

    private CustomerRepository repository;

    @BeforeEach
    void setUp() {
        repository = new CustomerRepository();
    }

    // --- findAll ---

    @Test
    void findAll_returnsAllThreeSeededUsers() {
        List<CustomerDto> result = repository.findAll();
        assertEquals(3, result.size());
    }

    @Test
    void findAll_containsExpectedNames() {
        List<String> names = repository.findAll().stream().map(CustomerDto::getName).toList();
        assertTrue(names.contains("Alice"));
        assertTrue(names.contains("Bob"));
        assertTrue(names.contains("Charlie"));
    }

    // --- findById (positive) ---

    @Test
    void findById_returnsAlice_whenIdIsOne() {
        Optional<CustomerDto> result = repository.findById(1L);
        assertTrue(result.isPresent());
        assertEquals("Alice", result.get().getName());
        assertEquals("alice@example.com", result.get().getEmail());
        assertEquals("ADMIN", result.get().getRole());
    }

    @Test
    void findById_returnsBob_whenIdIsTwo() {
        Optional<CustomerDto> result = repository.findById(2L);
        assertTrue(result.isPresent());
        assertEquals("Bob", result.get().getName());
    }

    @Test
    void findById_returnsCharlie_whenIdIsThree() {
        Optional<CustomerDto> result = repository.findById(3L);
        assertTrue(result.isPresent());
        assertEquals("Charlie", result.get().getName());
    }

    // --- findById (negative) ---

    @Test
    void findById_returnsEmpty_whenIdDoesNotExist() {
        assertTrue(repository.findById(999L).isEmpty());
    }

    @Test
    void findById_returnsEmpty_whenIdIsZero() {
        assertTrue(repository.findById(0L).isEmpty());
    }

    @Test
    void findById_returnsEmpty_whenIdIsNegative() {
        assertTrue(repository.findById(-1L).isEmpty());
    }

    // --- existsById (positive) ---

    @Test
    void existsById_returnsTrue_forEachSeededId() {
        assertTrue(repository.existsById(1L));
        assertTrue(repository.existsById(2L));
        assertTrue(repository.existsById(3L));
    }

    // --- existsById (negative) ---

    @Test
    void existsById_returnsFalse_whenIdDoesNotExist() {
        assertFalse(repository.existsById(99L));
    }

    @Test
    void existsById_returnsFalse_whenIdIsZero() {
        assertFalse(repository.existsById(0L));
    }

    // --- count ---

    @Test
    void count_returnsThree() {
        assertEquals(3L, repository.count());
    }
}
