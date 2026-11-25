package com.example.ticketreservation.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Service;

import com.example.ticketreservation.dto.StatsResponse;
import com.example.ticketreservation.model.Reservation;
import com.example.ticketreservation.model.ReservationStatus;
import com.example.ticketreservation.model.Role;
import com.example.ticketreservation.repository.EventRepository;
import com.example.ticketreservation.repository.ReservationRepository;
import com.example.ticketreservation.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final ReservationRepository reservationRepository;

    public StatsResponse getStats() {

        List<Reservation> confirmed = reservationRepository
                .findByStatus(ReservationStatus.CONFIRMED);

        long ticketsSold = confirmed.stream()
                .mapToLong(Reservation::getSeats)
                .sum();

        BigDecimal totalRevenue = confirmed.stream()
                .map(Reservation::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new StatsResponse(
                userRepository.count(),
                userRepository.countByRole(Role.ADMIN),
                userRepository.countByRole(Role.ORGANIZER),
                userRepository.countByRole(Role.CUSTOMER),
                eventRepository.count(),
                reservationRepository.count(),
                confirmed.size(),
                reservationRepository.countByStatus(
                        ReservationStatus.CANCELLED
                ),
                ticketsSold,
                totalRevenue
        );
    }
}