package com.example.ticketreservation.dto;

import com.example.ticketreservation.model.Role;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserUpdateRequest(

        @Size(max = 100)
        String fullName,

        Role role,

        @Pattern(regexp = "^(?:|.{6,72})$")
        String password

) {
}