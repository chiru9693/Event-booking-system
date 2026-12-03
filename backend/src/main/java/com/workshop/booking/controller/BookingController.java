package com.workshop.booking.controller;

import com.workshop.booking.dto.BookingDtos.*;
import com.workshop.booking.security.AuthenticatedUser;
import com.workshop.booking.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/events/{eventId}/holds")
    public ResponseEntity<HoldResponse> placeHold(@AuthenticationPrincipal AuthenticatedUser user,
                                                  @PathVariable Long eventId,
                                                  @Valid @RequestBody CreateHoldRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(bookingService.placeHold(user.id(), eventId, request.seats()));
    }

    @PostMapping("/holds/{holdId}/confirm")
    public ResponseEntity<BookingResponse> confirmHold(@AuthenticationPrincipal AuthenticatedUser user,
                                                       @PathVariable Long holdId,
                                                       @RequestHeader(value = "Idempotency-Key", required = false) String headerKey,
                                                       @RequestBody(required = false) ConfirmHoldRequest body) {
        String key = (headerKey != null && !headerKey.isBlank())
                ? headerKey
                : (body != null ? body.idempotencyKey() : null);
        return ResponseEntity.ok(bookingService.confirmHold(user.id(), holdId, key));
    }

    @PostMapping("/holds/{holdId}/cancel")
    public ResponseEntity<HoldResponse> cancelHoldPost(@AuthenticationPrincipal AuthenticatedUser user,
                                                       @PathVariable Long holdId) {
        return ResponseEntity.ok(bookingService.cancelHold(user.id(), holdId));
    }

    @DeleteMapping("/holds/{holdId}")
    public ResponseEntity<HoldResponse> cancelHoldDelete(@AuthenticationPrincipal AuthenticatedUser user,
                                                         @PathVariable Long holdId) {
        return ResponseEntity.ok(bookingService.cancelHold(user.id(), holdId));
    }

    @PostMapping("/bookings/{bookingId}/cancel")
    public ResponseEntity<BookingResponse> cancelBookingPost(@AuthenticationPrincipal AuthenticatedUser user,
                                                             @PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.cancelBooking(user.id(), bookingId));
    }

    @DeleteMapping("/bookings/{bookingId}")
    public ResponseEntity<BookingResponse> cancelBookingDelete(@AuthenticationPrincipal AuthenticatedUser user,
                                                               @PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.cancelBooking(user.id(), bookingId));
    }

    @GetMapping("/my/bookings")
    public ResponseEntity<MyBookingsResponse> myBookings(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(bookingService.getMyBookings(user.id()));
    }
}
