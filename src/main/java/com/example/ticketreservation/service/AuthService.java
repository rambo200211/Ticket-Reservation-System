package com.example.ticketreservation.service;

import com.example.ticketreservation.dto.*;
import com.example.ticketreservation.exception.ApiException;
import com.example.ticketreservation.model.AppUser;
import com.example.ticketreservation.model.Role;
import com.example.ticketreservation.repository.UserRepository;
import com.example.ticketreservation.security.JwtService;
import com.example.ticketreservation.model.ReservationStatus;
import com.example.ticketreservation.repository.ReservationRepository;
import com.example.ticketreservation.repository.EventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final ReservationRepository reservationRepository;
    private final EventRepository eventRepository;

    public UserResponse register(RegisterRequest request) {

        if (request.role() != Role.CUSTOMER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Public registration only allows CUSTOMER accounts"
            );
        }

        return persistUser(request);
    }

    public UserResponse createUser(RegisterRequest request) {

        if (currentUser().getRole() != Role.ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Only administrators can create users"
            );
        }

        return persistUser(request);
    }

    private UserResponse persistUser(RegisterRequest request) {

        String username = request.username().trim();

        if (userRepository.existsByUsername(username)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Username already exists"
            );
        }

        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Password must not exceed 72 UTF-8 bytes"
            );
        }

        AppUser user = AppUser.builder()
                .username(username)
                .password(
                        passwordEncoder.encode(request.password())
                )
                .fullName(request.fullName().trim())
                .role(request.role())
                .build();

        return toResponse(userRepository.save(user));
    }

    public AuthResponse login(LoginRequest request) {

        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.username().trim(),
                        request.password()
                )
        );

        AppUser user = userRepository
                .findByUsername(request.username().trim())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Invalid credentials"
                ));

        String token = jwtService.generateToken(user);

        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationMs(),
                user.getUsername(),
                user.getFullName(),
                user.getRole()
        );
    }

    public AppUser currentUser() {

        var authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication == null) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication required"
            );
        }

        return userRepository
                .findByUsername(authentication.getName())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found"
                ));
    }

    public UserResponse me() {
        return toResponse(currentUser());
    }

    public List<UserResponse> getAllUsers() {

        return userRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public UserResponse updateUser(String id, UserUpdateRequest request) {

        AppUser administrator = currentUser();
        if (administrator.getRole() != Role.ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Only administrators can update users"
            );
        }

        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        if (administrator.getId().equals(user.getId())
                && request.role() != null
                && request.role() != Role.ADMIN) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "You cannot remove your own ADMIN role"
            );
        }

        if (request.fullName() != null) {
            String fullName = request.fullName().trim();
            if (fullName.isEmpty()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Full name must not be blank"
                );
            }
            user.setFullName(fullName);
        }

        if (request.role() != null) {
            user.setRole(request.role());
        }

        if (request.password() != null && !request.password().isBlank()) {
            int passwordBytes = request.password()
                    .getBytes(StandardCharsets.UTF_8)
                    .length;
            if (request.password().length() < 6 || passwordBytes > 72) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Password must be at least 6 characters and no more than 72 UTF-8 bytes"
                );
            }
            user.setPassword(passwordEncoder.encode(request.password()));
        }

        return toResponse(userRepository.save(user));
    }

    public void deleteUser(String id) {

        AppUser administrator = currentUser();
        if (administrator.getRole() != Role.ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Only administrators can delete users"
            );
        }

        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        if (administrator.getId().equals(user.getId())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "You cannot delete the currently logged-in admin account"
            );
        }

        if (reservationRepository.existsByCustomerIdAndStatus(
                user.getId(),
                ReservationStatus.CONFIRMED
        )) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Cannot delete a user with confirmed reservations"
            );
        }

        if (!eventRepository.findByOrganizerId(user.getId()).isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Cannot delete an organizer who still owns events"
            );
        }

        userRepository.delete(user);
    }

    private UserResponse toResponse(AppUser user) {

        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getRole()
        );
    }
}