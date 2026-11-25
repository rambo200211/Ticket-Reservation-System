package com.example.ticketreservation.dto;

import com.example.ticketreservation.model.Role;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequest(

        @NotBlank
        String username,

        @NotBlank
        @Size(min = 6, max = 72)
        String password,

        @NotBlank
        String fullName,

        @NotNull
        Role role

) {
}