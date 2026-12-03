package com.workshop.booking.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class EventDtos {

    private EventDtos() {
    }

    public record CreateEventRequest(
            @NotBlank(message = "Workshop name is required")
            @Size(min = 2, max = 200, message = "Workshop name must be between 2 and 200 characters")
            String name,

            @Min(value = 1, message = "Capacity must be at least 1 seat")
            int capacity,

            @Size(max = 2000, message = "Description cannot exceed 2000 characters")
            String description,

            @Size(max = 120, message = "Instructor cannot exceed 120 characters")
            String instructor,

            @Size(max = 200, message = "Location cannot exceed 200 characters")
            String location,

            Instant scheduledAt
    ) {
    }

    public record EventResponse(
            Long id,
            String name,
            String description,
            String instructor,
            String location,
            Instant scheduledAt,
            Long organizerId,
            String organizerName,
            int capacity,
            int activeHolds,
            int confirmedBookings,
            int available,
            Instant createdAt
    ) {
    }

    public record ReconcileResponse(
            Long eventId,
            String eventName,
            int capacity,
            int counterHeldSeats,
            int sumActiveHolds,
            int counterConfirmedSeats,
            int sumConfirmedBookings,
            int available,
            boolean reconciled
    ) {
    }
}
