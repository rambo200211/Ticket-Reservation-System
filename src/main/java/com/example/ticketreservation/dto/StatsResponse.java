package com.example.ticketreservation.dto;

import java.math.BigDecimal;

public record StatsResponse(

        long totalUsers,
        long totalAdmins,
        long totalOrganizers,
        long totalCustomers,
        long totalEvents,
        long totalReservations,
        long confirmedReservations,
        long cancelledReservations,
        long ticketsSold,
        BigDecimal totalRevenue

) {
}