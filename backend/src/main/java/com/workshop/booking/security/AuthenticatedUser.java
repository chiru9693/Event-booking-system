package com.workshop.booking.security;

public record AuthenticatedUser(Long id, String email, String name) {
}
