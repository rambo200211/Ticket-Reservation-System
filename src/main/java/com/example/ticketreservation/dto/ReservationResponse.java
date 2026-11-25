package com.example.ticketreservation.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.ticketreservation.model.ReservationStatus;

public record ReservationResponse(

        String id,
        String reservationCode,
        String customerId,
        String eventId,
        int seats,
        BigDecimal totalAmount,
        ReservationStatus status,
        LocalDateTime createdAt

) {
}