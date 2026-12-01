package com.example.ticketreservation.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReservationUpdateRequest(

        @NotNull
        @Min(1)
        @Max(10)
        Integer seats

) {
}