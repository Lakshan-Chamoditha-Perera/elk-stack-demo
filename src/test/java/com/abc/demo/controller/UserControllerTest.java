package com.abc.demo.controller;

import com.abc.demo.dto.CustomerDto;
import com.abc.demo.repository.CustomerRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(UserController.class)
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CustomerRepository customerRepository;

    private CustomerDto alice() {
        return new CustomerDto(1L, "Alice", "alice@example.com", "ADMIN",
                "4001123456789010", "4111111111111001", "12/28");
    }

    private CustomerDto bob() {
        return new CustomerDto(2L, "Bob", "bob@example.com", "USER",
                "4001234567890120", "4111111111112002", "06/27");
    }

    private String json(Object obj) throws Exception {
        return objectMapper.writeValueAsString(obj);
    }

    // ─── GET /users ────────────────────────────────────────────────────────────

    @Test
    void getAllUsers_returnsOkWithAllUsers() throws Exception {
        when(customerRepository.findAll()).thenReturn(List.of(alice(), bob()));

        mockMvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Alice"))
                .andExpect(jsonPath("$[1].name").value("Bob"));
    }

    @Test
    void getAllUsers_returnsOkWithEmptyList_whenStoreIsEmpty() throws Exception {
        when(customerRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ─── GET /users/{id} ───────────────────────────────────────────────────────

    @Test
    void getUserById_returnsOkWithUser_whenIdExists() throws Exception {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(alice()));

        mockMvc.perform(get("/users/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void getUserById_returnsBadRequest_whenIdIsZero() throws Exception {
        mockMvc.perform(get("/users/0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getUserById_returnsBadRequest_whenIdIsNegative() throws Exception {
        mockMvc.perform(get("/users/-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getUserById_returnsNotFound_whenUserDoesNotExist() throws Exception {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/users/99"))
                .andExpect(status().isNotFound());
    }

    // ─── POST /users ───────────────────────────────────────────────────────────

    @Test
    void createUser_returnsCreated_whenAllFieldsAreValid() throws Exception {
        when(customerRepository.count()).thenReturn(3L);
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.name").value("Dave"))
                .andExpect(jsonPath("$.email").value("dave@example.com"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void createUser_assignsDefaultRole_whenRoleIsNull() throws Exception {
        when(customerRepository.count()).thenReturn(3L);
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", null,
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void createUser_returnsBadRequest_whenNameIsNull() throws Exception {
        CustomerDto body = new CustomerDto(null, null, "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenNameIsBlank() throws Exception {
        CustomerDto body = new CustomerDto(null, "   ", "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenEmailIsNull() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", null, "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenEmailIsBlank() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "  ", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenEmailHasNoAtSign() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "notanemail", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenAccountNumberIsNull() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                null, "9876543210987654", "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenCardNumberIsNull() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                "1234567890123456", null, "01/30");

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_returnsBadRequest_whenExpirationDateIsNull() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", null);

        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    // ─── PUT /users/{id} ───────────────────────────────────────────────────────

    @Test
    void updateUser_returnsOkWithUpdatedUser_whenUserExists() throws Exception {
        when(customerRepository.existsById(1L)).thenReturn(true);
        CustomerDto body = new CustomerDto(null, "Alice Updated", "alice_new@example.com", "ADMIN",
                "4001123456789010", "4111111111111001", "12/29");

        mockMvc.perform(put("/users/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Alice Updated"))
                .andExpect(jsonPath("$.email").value("alice_new@example.com"));
    }

    @Test
    void updateUser_usesDefaults_whenAllFieldsAreNull() throws Exception {
        when(customerRepository.existsById(2L)).thenReturn(true);
        CustomerDto body = new CustomerDto(null, null, null, null, null, null, null);

        mockMvc.perform(put("/users/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Unknown"))
                .andExpect(jsonPath("$.email").value("unknown@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.accountNumber").value("0000000000000000"))
                .andExpect(jsonPath("$.cardNumber").value("0000000000000000"))
                .andExpect(jsonPath("$.expirationDate").value("00/00"));
    }

    @Test
    void updateUser_returnsBadRequest_whenIdIsZero() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(put("/users/0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateUser_returnsBadRequest_whenIdIsNegative() throws Exception {
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(put("/users/-5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateUser_returnsNotFound_whenUserDoesNotExist() throws Exception {
        when(customerRepository.existsById(99L)).thenReturn(false);
        CustomerDto body = new CustomerDto(null, "Dave", "dave@example.com", "USER",
                "1234567890123456", "9876543210987654", "01/30");

        mockMvc.perform(put("/users/99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isNotFound());
    }

    // ─── DELETE /users/{id} ────────────────────────────────────────────────────

    @Test
    void deleteUser_returnsNoContent_whenUserExists() throws Exception {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(alice()));

        mockMvc.perform(delete("/users/1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteUser_returnsBadRequest_whenIdIsZero() throws Exception {
        mockMvc.perform(delete("/users/0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteUser_returnsBadRequest_whenIdIsNegative() throws Exception {
        mockMvc.perform(delete("/users/-3"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteUser_returnsNotFound_whenUserDoesNotExist() throws Exception {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(delete("/users/99"))
                .andExpect(status().isNotFound());
    }
}
