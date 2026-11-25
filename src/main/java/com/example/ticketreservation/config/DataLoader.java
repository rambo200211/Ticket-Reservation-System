package com.example.ticketreservation.config;

import com.example.ticketreservation.model.AppUser;
import com.example.ticketreservation.model.Event;
import com.example.ticketreservation.model.Reservation;
import com.example.ticketreservation.model.Role;
import com.example.ticketreservation.repository.EventRepository;
import com.example.ticketreservation.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.seed.enabled",
        havingValue = "true"
)
public class DataLoader implements CommandLineRunner {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final PasswordEncoder passwordEncoder;
    private final MongoTemplate mongoTemplate;

    @Override
    public void run(String... args) {

        createCollectionIfMissing(AppUser.class);
        createCollectionIfMissing(Event.class);
        createCollectionIfMissing(Reservation.class);

        createUser(
                "admin",
                "admin123",
                "System Administrator",
                Role.ADMIN
        );

        AppUser organizer = createUser(
                "organizer",
                "organizer123",
                "Event Organizer",
                Role.ORGANIZER
        );

        createUser(
                "customer",
                "customer123",
                "Sample Customer",
                Role.CUSTOMER
        );

        if (eventRepository.count() == 0) {

            Event event1 = Event.builder()
                    .name("Music Concert")
                    .description("Live music event")
                    .venue("Colombo")
                    .eventDate(LocalDateTime.now().plusMonths(3))
                    .totalSeats(100)
                    .availableSeats(100)
                    .ticketPrice(new BigDecimal("1500"))
                    .organizerId(organizer.getId())
                    .build();

            Event event2 = Event.builder()
                    .name("Technology Conference")
                    .description("Technology and innovation event")
                    .venue("Negombo")
                    .eventDate(LocalDateTime.now().plusMonths(4))
                    .totalSeats(50)
                    .availableSeats(50)
                    .ticketPrice(new BigDecimal("2000"))
                    .organizerId(organizer.getId())
                    .build();

            eventRepository.save(event1);
            eventRepository.save(event2);
        }

        System.out.println("Sample data initialized successfully");
    }

    private void createCollectionIfMissing(Class<?> entityClass) {

        if (!mongoTemplate.collectionExists(entityClass)) {
            mongoTemplate.createCollection(entityClass);
        }
    }

    private AppUser createUser(
            String username,
            String password,
            String fullName,
            Role role
    ) {

        return userRepository.findByUsername(username)
                .orElseGet(() -> userRepository.save(
                        AppUser.builder()
                                .username(username)
                                .password(
                                        passwordEncoder.encode(password)
                                )
                                .fullName(fullName)
                                .role(role)
                                .build()
                ));
    }
}