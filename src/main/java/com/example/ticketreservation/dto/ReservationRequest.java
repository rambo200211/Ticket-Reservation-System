package com.example.ticketreservation.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ReservationRequest(

        @NotBlank
        String eventId,

        @NotNull
        @Min(1)
        @Max(10)
        Integer seats

) {
}