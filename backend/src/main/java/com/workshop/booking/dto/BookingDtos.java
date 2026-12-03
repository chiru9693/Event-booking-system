package com.workshop.booking.dto;

import com.workshop.booking.domain.BookingStatus;
import com.workshop.booking.domain.HoldStatus;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.List;

public final class BookingDtos {

    private BookingDtos() {
    }

    public record CreateHoldRequest(
            @Min(value = 1, message = "Must hold at least 1 seat")
            int seats
    ) {
    }

    public record ConfirmHoldRequest(String idempotencyKey) {
    }

    public record HoldResponse(
            Long id,
            Long eventId,
            String eventName,
            Long userId,
            int seats,
            HoldStatus status,
            Instant expiresAt,
            long remainingSeconds,
            Instant createdAt
    ) {
    }

    public record BookingResponse(
            Long id,
            Long holdId,
            Long eventId,
            String eventName,
            Long userId,
            int seats,
            BookingStatus status,
            String idempotencyKey,
            Instant confirmedAt,
            Instant cancelledAt
    ) {
    }

    public record MyBookingsResponse(
            List<HoldResponse> holds,
            List<BookingResponse> bookings
    ) {
    }
}
