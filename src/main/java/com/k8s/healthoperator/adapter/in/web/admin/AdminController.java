package com.k8s.healthoperator.adapter.in.web.admin;

import com.k8s.healthoperator.adapter.in.web.admin.dto.UpdateUserRequest;
import com.k8s.healthoperator.adapter.in.web.auth.dto.UserResponse;
import com.k8s.healthoperator.adapter.out.persistence.RoleRepository;
import com.k8s.healthoperator.adapter.out.persistence.UserRepository;
import com.k8s.healthoperator.domain.model.Role;
import com.k8s.healthoperator.domain.model.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    @GetMapping("/users")
    public ResponseEntity<List<UserResponse>> listUsers(
            @RequestParam(required = false) String search) {
        List<User> users;
        if (search != null && !search.isBlank()) {
            users = userRepository.searchUsers(search);
        } else {
            users = userRepository.findAll();
        }
        return ResponseEntity.ok(users.stream().map(UserResponse::fromUser).toList());
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<UserResponse> getUser(@PathVariable UUID id) {
        User user = userRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
        return ResponseEntity.ok(UserResponse.fromUser(user));
    }

    @PutMapping("/users/{id}")
    public ResponseEntity<UserResponse> updateUser(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request) {
        User user = userRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (request.getFirstName() != null) user.setFirstName(request.getFirstName());
        if (request.getLastName() != null) user.setLastName(request.getLastName());
        if (request.getEmail() != null) {
            user.setEmail(request.getEmail());
            user.setUsername(request.getEmail());
        }
        if (request.getActive() != null) user.setEnabled(request.getActive());

        if (request.getRole() != null) {
            Role role = roleRepository.findByName(request.getRole())
                .orElseThrow(() -> new IllegalArgumentException("Invalid role: " + request.getRole()));
            user.getRoles().clear();
            user.getRoles().add(role);
        }

        user.setFullName(user.getFirstName() + " " + user.getLastName());
        user = userRepository.save(user);
        return ResponseEntity.ok(UserResponse.fromUser(user));
    }

    @PutMapping("/users/{id}/deactivate")
    public ResponseEntity<Void> deactivateUser(@PathVariable UUID id) {
        User user = userRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
        user.setEnabled(false);
        userRepository.save(user);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/users/{id}/activate")
    public ResponseEntity<Void> activateUser(@PathVariable UUID id) {
        User user = userRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
        user.setEnabled(true);
        userRepository.save(user);
        return ResponseEntity.ok().build();
    }
}
