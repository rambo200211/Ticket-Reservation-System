package com.example.ticketreservation.service;

import com.example.ticketreservation.dto.EventRequest;
import com.example.ticketreservation.dto.EventResponse;
import com.example.ticketreservation.exception.ApiException;
import com.example.ticketreservation.model.AppUser;
import com.example.ticketreservation.model.Event;
import com.example.ticketreservation.model.Role;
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

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EventService {

    private final EventRepository eventRepository;
    private final ReservationRepository reservationRepository;
    private final MongoTemplate mongoTemplate;
    private final AuthService authService;

    public List<EventResponse> getAllEvents(String search) {

        List<Event> events;

        if (search == null || search.isBlank()) {
            events = eventRepository.findAll();
        } else {
            events = eventRepository
                    .findByNameContainingIgnoreCase(search.trim());
        }

        return events.stream()
                .map(this::toResponse)
                .toList();
    }

    public EventResponse getEvent(String id) {
        return toResponse(findEvent(id));
    }

    public Event findEvent(String id) {

        return eventRepository.findById(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Event not found"
                ));
    }

    public EventResponse createEvent(EventRequest request) {

        AppUser user = authService.currentUser();

        Event event = Event.builder()
                .name(request.name())
                .description(request.description())
                .venue(request.venue())
                .eventDate(request.eventDate())
                .totalSeats(request.totalSeats())
                .availableSeats(request.totalSeats())
                .ticketPrice(request.ticketPrice())
                .organizerId(user.getId())
                .build();

        return toResponse(eventRepository.save(event));
    }

    public synchronized EventResponse updateEvent(
            String id,
            EventRequest request
    ) {

        Event event = findEvent(id);
        AppUser user = authService.currentUser();

        if (user.getRole() != Role.ADMIN &&
                !user.getId().equals(event.getOrganizerId())) {

            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "You can only update your own events"
            );
        }

        int bookedSeats = event.getTotalSeats()
                - event.getAvailableSeats();

        if (request.totalSeats() < bookedSeats) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Total seats cannot be less than booked seats"
            );
        }

        int difference = request.totalSeats()
                - event.getTotalSeats();

        Query query = Query.query(
                Criteria.where("_id").is(id)
                        .and("totalSeats").is(event.getTotalSeats())
                        .and("availableSeats")
                        .is(event.getAvailableSeats())
        );

        Update update = new Update()
                .set("name", request.name())
                .set("description", request.description())
                .set("venue", request.venue())
                .set("eventDate", request.eventDate())
                .set("totalSeats", request.totalSeats())
                .set("ticketPrice", request.ticketPrice())
                .inc("availableSeats", difference);

        Event updated = mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                Event.class
        );

        if (updated == null) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Event was modified. Please try again"
            );
        }

        return toResponse(updated);
    }

    public synchronized void deleteEvent(String id) {

        findEvent(id);

        if (reservationRepository.existsByEventId(id)) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Cannot delete an event with reservations"
            );
        }

        eventRepository.deleteById(id);
    }

    public synchronized Event takeSeats(
            String eventId,
            int seats
    ) {

        findEvent(eventId);

        Query query = Query.query(
                Criteria.where("_id").is(eventId)
                        .and("availableSeats").gte(seats)
                        .and("eventDate").gt(LocalDateTime.now())
        );

        Update update = new Update()
                .inc("availableSeats", -seats);

        Event event = mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                Event.class
        );

        if (event == null) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Not enough available seats or event has ended"
            );
        }

        return event;
    }

    public synchronized void releaseSeats(
            String eventId,
            int seats
    ) {

        Event event = findEvent(eventId);

        Query query = Query.query(
                Criteria.where("_id").is(eventId)
                        .and("totalSeats").is(event.getTotalSeats())
                        .and("availableSeats")
                        .lte(event.getTotalSeats() - seats)
        );

        Update update = new Update()
                .inc("availableSeats", seats);

        var result = mongoTemplate.updateFirst(
                query,
                update,
                Event.class
        );

        if (result.getModifiedCount() != 1) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Unable to release seats"
            );
        }
    }

    private EventResponse toResponse(Event event) {

        return new EventResponse(
                event.getId(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getEventDate(),
                event.getTotalSeats(),
                event.getAvailableSeats(),
                event.getTicketPrice(),
                event.getOrganizerId()
        );
    }
}