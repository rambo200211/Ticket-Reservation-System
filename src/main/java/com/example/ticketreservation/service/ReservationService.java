package com.example.ticketreservation.service;

import com.example.ticketreservation.dto.ReservationRequest;
import com.example.ticketreservation.dto.ReservationResponse;
import com.example.ticketreservation.exception.ApiException;
import com.example.ticketreservation.model.*;
import com.example.ticketreservation.repository.EventRepository;
import com.example.ticketreservation.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReservationService {

    private final ReservationRepository reservationRepository;
    private final EventRepository eventRepository;
    private final EventService eventService;
    private final AuthService authService;
    private final MongoTemplate mongoTemplate;

    public ReservationResponse reserve(
            ReservationRequest request
    ) {

        AppUser customer = authService.currentUser();

        if (customer.getRole() != Role.CUSTOMER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Only customers can reserve tickets"
            );
        }

        int seats = request.seats();

        if (seats < 1 || seats > 10) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Seats must be between 1 and 10"
            );
        }

        synchronized (eventService) {

            String code = generateReservationCode();

            Event event = eventService.takeSeats(
                    request.eventId(),
                    seats
            );

            Reservation reservation = Reservation.builder()
                    .reservationCode(code)
                    .customerId(customer.getId())
                    .eventId(event.getId())
                    .seats(seats)
                    .totalAmount(
                            event.getTicketPrice().multiply(
                                    BigDecimal.valueOf(seats)
                            )
                    )
                    .status(ReservationStatus.CONFIRMED)
                    .createdAt(LocalDateTime.now())
                    .build();

            try {

                return toResponse(
                        reservationRepository.save(reservation)
                );

            } catch (RuntimeException ex) {

                eventService.releaseSeats(event.getId(), seats);

                throw ex;
            }
        }
    }

    public List<ReservationResponse> getMyReservations() {

        AppUser customer = authService.currentUser();

        return reservationRepository
                .findByCustomerId(customer.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public List<ReservationResponse> getAllReservations() {

        AppUser user = authService.currentUser();

        if (user.getRole() == Role.ADMIN) {

            return reservationRepository.findAll()
                    .stream()
                    .map(this::toResponse)
                    .toList();
        }

        if (user.getRole() == Role.ORGANIZER) {

            List<String> eventIds = eventRepository
                    .findByOrganizerId(user.getId())
                    .stream()
                    .map(Event::getId)
                    .toList();

            if (eventIds.isEmpty()) {
                return List.of();
            }

            return reservationRepository
                    .findByEventIdIn(eventIds)
                    .stream()
                    .map(this::toResponse)
                    .toList();
        }

        throw new ApiException(
                HttpStatus.FORBIDDEN,
                "Access denied"
        );
    }

    public ReservationResponse updateReservation(String id, int newSeats) {

        if (newSeats < 1 || newSeats > 10) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Seats must be between 1 and 10"
            );
        }

        AppUser user = authService.currentUser();

        synchronized (eventService) {
            Reservation reservation = reservationRepository.findById(id)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "Reservation not found"
                    ));

            if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Only confirmed reservations can be updated"
                );
            }

            if (user.getRole() != Role.ADMIN &&
                    (user.getRole() != Role.CUSTOMER ||
                            !user.getId().equals(reservation.getCustomerId()))) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "You can only update your own reservations"
                );
            }

            int oldSeats = reservation.getSeats();
            if (oldSeats == newSeats) {
                return toResponse(reservation);
            }

            int difference = newSeats - oldSeats;
            if (difference > 0) {
                eventService.takeSeats(reservation.getEventId(), difference);
            } else {
                eventService.releaseSeats(reservation.getEventId(), -difference);
            }

            try {
                Event event = eventService.findEvent(reservation.getEventId());
                reservation.setSeats(newSeats);
                reservation.setTotalAmount(
                        event.getTicketPrice().multiply(BigDecimal.valueOf(newSeats))
                );
                return toResponse(reservationRepository.save(reservation));
            } catch (RuntimeException ex) {
                if (difference > 0) {
                    eventService.releaseSeats(reservation.getEventId(), difference);
                } else {
                    eventService.takeSeats(reservation.getEventId(), -difference);
                }
                throw ex;
            }
        }
    }

    public ReservationResponse cancelReservation(String id) {

        AppUser user = authService.currentUser();

        synchronized (eventService) {

            Reservation reservation = reservationRepository
                    .findById(id)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "Reservation not found"
                    ));

            if (user.getRole() != Role.ADMIN &&
                    (user.getRole() != Role.CUSTOMER ||
                    !user.getId().equals(
                            reservation.getCustomerId()
                    ))) {

                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "You can only cancel your own reservations"
                );
            }

            Query query = Query.query(
                    Criteria.where("_id").is(id)
                            .and("status")
                            .is(ReservationStatus.CONFIRMED)
            );

            Update update = new Update()
                    .set("status", ReservationStatus.CANCELLED);

            Reservation cancelled = mongoTemplate.findAndModify(
                    query,
                    update,
                    FindAndModifyOptions.options().returnNew(true),
                    Reservation.class
            );

            if (cancelled == null) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Reservation is already cancelled"
                );
            }

            try {

                eventService.releaseSeats(
                        cancelled.getEventId(),
                        cancelled.getSeats()
                );

            } catch (RuntimeException ex) {

                mongoTemplate.updateFirst(
                        Query.query(
                                Criteria.where("_id").is(id)
                                        .and("status")
                                        .is(ReservationStatus.CANCELLED)
                        ),
                        new Update().set(
                                "status",
                                ReservationStatus.CONFIRMED
                        ),
                        Reservation.class
                );

                throw ex;
            }

            return toResponse(cancelled);
        }
    }

    private String generateReservationCode() {

        String code;

        do {

            code = "TKT-" + UUID.randomUUID()
                    .toString()
                    .substring(0, 8)
                    .toUpperCase(Locale.ROOT);

        } while (
                reservationRepository.existsByReservationCode(code)
        );

        return code;
    }

    private ReservationResponse toResponse(
            Reservation reservation
    ) {

        return new ReservationResponse(
                reservation.getId(),
                reservation.getReservationCode(),
                reservation.getCustomerId(),
                reservation.getEventId(),
                reservation.getSeats(),
                reservation.getTotalAmount(),
                reservation.getStatus(),
                reservation.getCreatedAt()
        );
    }
}