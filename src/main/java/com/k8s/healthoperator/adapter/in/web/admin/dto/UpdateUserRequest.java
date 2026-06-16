package com.k8s.healthoperator.adapter.in.web.admin.dto;

import jakarta.validation.constraints.Email;
import lombok.Data;

@Data
public class UpdateUserRequest {
    private String firstName;
    private String lastName;

    @Email(message = "Invalid email format")
    private String email;
    private Boolean active;
    private String role;
}
