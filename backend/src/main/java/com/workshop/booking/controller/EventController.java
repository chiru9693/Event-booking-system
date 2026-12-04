
package com.workshop.booking.controller;

import com.workshop.booking.dto.EventDtos.CreateEventRequest;
import com.workshop.booking.dto.EventDtos.EventResponse;
import com.workshop.booking.dto.EventDtos.ReconcileResponse;
import com.workshop.booking.security.AuthenticatedUser;
import com.workshop.booking.service.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    public ResponseEntity<EventResponse> createEvent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(eventService.createEvent(user, request));
    }

    @GetMapping
    public ResponseEntity<List<EventResponse>> listEvents() {
        return ResponseEntity.ok(eventService.listEvents());
    }

    @GetMapping("/{eventId}")
    public ResponseEntity<EventResponse> getEvent(@PathVariable Long eventId) {
        return ResponseEntity.ok(eventService.getEvent(eventId));
    }

    @GetMapping("/{eventId}/reconcile")
    public ResponseEntity<ReconcileResponse> reconcile(@PathVariable Long eventId) {
        return ResponseEntity.ok(eventService.reconcileEvent(eventId));
    }

    @PatchMapping("/capacity")
    public ResponseEntity<EventResponse> updateCapacity(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam String name,
            @RequestParam int capacity) {
        return ResponseEntity.ok(
                eventService.updateWorkshopCapacity(user, name, capacity)
        );
    }
}
