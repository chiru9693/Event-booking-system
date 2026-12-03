package com.workshop.booking.service;

import com.workshop.booking.config.AppProperties;
import com.workshop.booking.domain.*;
import com.workshop.booking.dto.BookingDtos.BookingResponse;
import com.workshop.booking.dto.BookingDtos.HoldResponse;
import com.workshop.booking.dto.BookingDtos.MyBookingsResponse;
import com.workshop.booking.exception.ApiException;
import com.workshop.booking.repository.BookingRepository;
import com.workshop.booking.repository.EventRepository;
import com.workshop.booking.repository.HoldRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class BookingService {

    private final EventRepository eventRepository;
    private final HoldRepository holdRepository;
    private final BookingRepository bookingRepository;
    private final HoldExpiryService holdExpiryService;
    private final AppProperties appProperties;

    public BookingService(EventRepository eventRepository,
                          HoldRepository holdRepository,
                          BookingRepository bookingRepository,
                          HoldExpiryService holdExpiryService,
                          AppProperties appProperties) {
        this.eventRepository = eventRepository;
        this.holdRepository = holdRepository;
        this.bookingRepository = bookingRepository;
        this.holdExpiryService = holdExpiryService;
        this.appProperties = appProperties;
    }

    @Transactional
    public HoldResponse placeHold(Long userId, Long eventId, int seats) {
        if (seats < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SEATS", "Must request at least 1 seat.");
        }

        WorkshopEvent event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "Workshop event not found."));
        String eventName = event.getName();

        Instant now = Instant.now();
        holdExpiryService.expireForAlreadyLockedEvent(eventId, now);

        int updated = eventRepository.reserveHeldSeats(eventId, seats);
        if (updated == 0) {
            WorkshopEvent latest = eventRepository.findById(eventId).orElse(event);
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INSUFFICIENT_SEATS",
                    "Not enough seats available. Requested " + seats + ", available " + latest.getAvailableSeats() + "."
            );
        }

        Instant expiresAt = now.plusSeconds(appProperties.getHoldTtlSeconds());
        SeatHold saved = holdRepository.saveAndFlush(
                new SeatHold(eventId, userId, seats, HoldStatus.ACTIVE, expiresAt, now)
        );
        return toHoldResponse(saved, eventName, now);
    }

    @Transactional
    public BookingResponse confirmHold(Long userId, Long holdId, String rawIdempotencyKey) {
        if (rawIdempotencyKey == null || rawIdempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required to confirm a hold.");
        }
        String idempotencyKey = rawIdempotencyKey.trim();
        if (idempotencyKey.length() > 128) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must not exceed 128 characters.");
        }

        // Fast-path idempotency check (also re-checked under event lock below for concurrent retries)
        Optional<Booking> preExisting = bookingRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (preExisting.isPresent()) {
            Booking existing = preExisting.get();
            if (!existing.getHoldId().equals(holdId)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                        "Idempotency key was already used for a different hold.");
            }
            return toBookingResponse(existing, loadEventName(existing.getEventId()));
        }

        SeatHold hold = holdRepository.findById(holdId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "HOLD_NOT_FOUND", "Seat hold not found."));

        // G4: Owners only
        if (!hold.getUserId().equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You can only confirm your own hold.");
        }

        // Acquire DB row lock on parent event first (consistent lock order prevents deadlocks)
        WorkshopEvent event = eventRepository.findByIdForUpdate(hold.getEventId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "Workshop event not found."));
        String eventName = event.getName();

        // Re-check idempotency inside the lock so concurrent identical confirms serialize safely
        Optional<Booking> lockedExisting = bookingRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (lockedExisting.isPresent()) {
            Booking existing = lockedExisting.get();
            if (!existing.getHoldId().equals(holdId)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                        "Idempotency key was already used for a different hold.");
            }
            return toBookingResponse(existing, eventName);
        }

        Instant now = Instant.now();
        holdExpiryService.expireForAlreadyLockedEvent(event.getId(), now);

        // Re-read hold after potential clearAutomatically during expiry
        SeatHold freshHold = holdRepository.findById(holdId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "HOLD_NOT_FOUND", "Seat hold not found."));

        if (freshHold.getStatus() == HoldStatus.CONFIRMED) {
            throw new ApiException(HttpStatus.CONFLICT, "HOLD_ALREADY_CONFIRMED",
                    "This hold was already confirmed with a different idempotency key.");
        }
        if (freshHold.getStatus() == HoldStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "HOLD_CANCELLED",
                    "This hold was cancelled and can no longer be confirmed.");
        }
        if (freshHold.getStatus() == HoldStatus.EXPIRED || !freshHold.getExpiresAt().isAfter(now)) {
            throw new ApiException(HttpStatus.CONFLICT, "HOLD_EXPIRED",
                    "This hold has expired and its seats have been returned to inventory.");
        }

        freshHold.setStatus(HoldStatus.CONFIRMED);
        freshHold.setUpdatedAt(now);
        holdRepository.saveAndFlush(freshHold);

        int updated = eventRepository.confirmHeldSeats(event.getId(), freshHold.getSeats());
        if (updated != 1) {
            throw new IllegalStateException("Seat reconciliation invariant failed while confirming hold " + holdId);
        }

        Booking booking = bookingRepository.saveAndFlush(new Booking(
                freshHold.getId(),
                freshHold.getEventId(),
                userId,
                freshHold.getSeats(),
                BookingStatus.CONFIRMED,
                idempotencyKey,
                now
        ));

        return toBookingResponse(booking, eventName);
    }

    @Transactional
    public HoldResponse cancelHold(Long userId, Long holdId) {
        SeatHold hold = holdRepository.findById(holdId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "HOLD_NOT_FOUND", "Seat hold not found."));

        // G4: Owners only
        if (!hold.getUserId().equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You can only cancel your own hold.");
        }

        WorkshopEvent event = eventRepository.findByIdForUpdate(hold.getEventId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "Workshop event not found."));
        String eventName = event.getName();

        Instant now = Instant.now();
        holdExpiryService.expireForAlreadyLockedEvent(event.getId(), now);

        SeatHold freshHold = holdRepository.findById(holdId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "HOLD_NOT_FOUND", "Seat hold not found."));

        if (freshHold.getStatus() == HoldStatus.CONFIRMED) {
            throw new ApiException(HttpStatus.CONFLICT, "HOLD_ALREADY_CONFIRMED",
                    "Hold is already confirmed into a booking. Cancel the booking instead.");
        }

        if (freshHold.getStatus() == HoldStatus.ACTIVE) {
            freshHold.setStatus(HoldStatus.CANCELLED);
            freshHold.setUpdatedAt(now);
            holdRepository.saveAndFlush(freshHold);

            int updated = eventRepository.releaseHeldSeats(event.getId(), freshHold.getSeats());
            if (updated != 1) {
                throw new IllegalStateException("Seat reconciliation invariant failed while cancelling hold " + holdId);
            }
        }

        return toHoldResponse(freshHold, eventName, now);
    }

    @Transactional
    public BookingResponse cancelBooking(Long userId, Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Booking not found."));

        // G4: Owners only
        if (!booking.getUserId().equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You can only cancel your own booking.");
        }

        WorkshopEvent event = eventRepository.findByIdForUpdate(booking.getEventId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "Workshop event not found."));
        String eventName = event.getName();

        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            booking.setStatus(BookingStatus.CANCELLED);
            booking.setCancelledAt(Instant.now());
            booking = bookingRepository.saveAndFlush(booking);

            int updated = eventRepository.releaseConfirmedSeats(event.getId(), booking.getSeats());
            if (updated != 1) {
                throw new IllegalStateException("Seat reconciliation invariant failed while cancelling booking " + bookingId);
            }
        }

        return toBookingResponse(booking, eventName);
    }

    public MyBookingsResponse getMyBookings(Long userId) {
        holdExpiryService.expireAllExpiredHolds();
        Instant now = Instant.now();

        List<SeatHold> holds = holdRepository.findByUserIdOrderByCreatedAtDesc(userId);
        List<Booking> bookings = bookingRepository.findByUserIdOrderByConfirmedAtDesc(userId);

        Map<Long, String> eventNames = eventRepository.findAll().stream()
                .collect(Collectors.toMap(WorkshopEvent::getId, WorkshopEvent::getName));

        List<HoldResponse> holdResponses = holds.stream()
                .map(h -> toHoldResponse(h, eventNames.getOrDefault(h.getEventId(), "Workshop #" + h.getEventId()), now))
                .toList();

        List<BookingResponse> bookingResponses = bookings.stream()
                .map(b -> toBookingResponse(b, eventNames.getOrDefault(b.getEventId(), "Workshop #" + b.getEventId())))
                .toList();

        return new MyBookingsResponse(holdResponses, bookingResponses);
    }

    private String loadEventName(Long eventId) {
        return eventRepository.findById(eventId)
                .map(WorkshopEvent::getName)
                .orElse("Workshop #" + eventId);
    }

    private HoldResponse toHoldResponse(SeatHold hold, String eventName, Instant now) {
        long remainingSeconds = 0;
        if (hold.getStatus() == HoldStatus.ACTIVE) {
            remainingSeconds = Math.max(0, Duration.between(now, hold.getExpiresAt()).getSeconds());
        }
        return new HoldResponse(
                hold.getId(),
                hold.getEventId(),
                eventName,
                hold.getUserId(),
                hold.getSeats(),
                hold.getStatus(),
                hold.getExpiresAt(),
                remainingSeconds,
                hold.getCreatedAt()
        );
    }

    private BookingResponse toBookingResponse(Booking booking, String eventName) {
        return new BookingResponse(
                booking.getId(),
                booking.getHoldId(),
                booking.getEventId(),
                eventName,
                booking.getUserId(),
                booking.getSeats(),
                booking.getStatus(),
                booking.getIdempotencyKey(),
                booking.getConfirmedAt(),
                booking.getCancelledAt()
        );
    }
}
