package com.example.ticketreservation.service;

import com.example.ticketreservation.dto.UserUpdateRequest;
import com.example.ticketreservation.exception.ApiException;
import com.example.ticketreservation.model.AppUser;
import com.example.ticketreservation.model.ReservationStatus;
import com.example.ticketreservation.model.Role;
import com.example.ticketreservation.repository.EventRepository;
import com.example.ticketreservation.repository.ReservationRepository;
import com.example.ticketreservation.repository.UserRepository;
import com.example.ticketreservation.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private UserRepository userRepository;
    private ReservationRepository reservationRepository;
    private EventRepository eventRepository;
    private AuthService authService;
    private AppUser administrator;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        reservationRepository = mock(ReservationRepository.class);
        eventRepository = mock(EventRepository.class);
        administrator = AppUser.builder()
                .id("admin-id")
                .username("admin")
                .role(Role.ADMIN)
                .build();

        authService = new AuthService(
                userRepository,
                mock(PasswordEncoder.class),
                mock(AuthenticationManager.class),
                mock(JwtService.class),
                reservationRepository,
                eventRepository
        );

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "token")
        );
        SecurityContextHolder.setContext(context);
        when(userRepository.findByUsername("admin"))
                .thenReturn(Optional.of(administrator));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void deleteUserRejectsDeletingCurrentAdministrator() {
        when(userRepository.findById("admin-id"))
                .thenReturn(Optional.of(administrator));

        ApiException error = assertThrows(
                ApiException.class,
                () -> authService.deleteUser("admin-id")
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(userRepository, never()).delete(administrator);
    }

    @Test
    void deleteUserRejectsCustomerWithConfirmedReservations() {
        AppUser customer = AppUser.builder()
                .id("customer-id")
                .role(Role.CUSTOMER)
                .build();
        when(userRepository.findById("customer-id"))
                .thenReturn(Optional.of(customer));
        when(reservationRepository.existsByCustomerIdAndStatus(
                "customer-id",
                ReservationStatus.CONFIRMED
        )).thenReturn(true);

        ApiException error = assertThrows(
                ApiException.class,
                () -> authService.deleteUser("customer-id")
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(userRepository, never()).delete(customer);
    }

    @Test
    void deleteUserRejectsOrganizerWhoOwnsEvents() {
        AppUser organizer = AppUser.builder()
                .id("organizer-id")
                .role(Role.ORGANIZER)
                .build();
        when(userRepository.findById("organizer-id"))
                .thenReturn(Optional.of(organizer));
        when(reservationRepository.existsByCustomerIdAndStatus(
                "organizer-id",
                ReservationStatus.CONFIRMED
        )).thenReturn(false);
        when(eventRepository.findByOrganizerId("organizer-id"))
                .thenReturn(List.of(
                        com.example.ticketreservation.model.Event.builder()
                                .id("event-id")
                                .build()
                ));

        ApiException error = assertThrows(
                ApiException.class,
                () -> authService.deleteUser("organizer-id")
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(userRepository, never()).delete(organizer);
    }

    @Test
    void updateUserRejectsRemovingOwnAdminRole() {
        when(userRepository.findById("admin-id"))
                .thenReturn(Optional.of(administrator));

        ApiException error = assertThrows(
                ApiException.class,
                () -> authService.updateUser(
                        "admin-id",
                        new UserUpdateRequest(null, Role.CUSTOMER, null)
                )
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(userRepository, never()).save(administrator);
    }
}
