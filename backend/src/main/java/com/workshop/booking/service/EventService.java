
package com.workshop.booking.service;

import com.workshop.booking.domain.WorkshopEvent;
import com.workshop.booking.dto.EventDtos.CreateEventRequest;
import com.workshop.booking.dto.EventDtos.EventResponse;
import com.workshop.booking.dto.EventDtos.ReconcileResponse;
import com.workshop.booking.exception.ApiException;
import com.workshop.booking.repository.BookingRepository;
import com.workshop.booking.repository.EventRepository;
import com.workshop.booking.repository.HoldRepository;
import com.workshop.booking.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class EventService {

    private final EventRepository eventRepository;
    private final HoldRepository holdRepository;
    private final BookingRepository bookingRepository;
    private final HoldExpiryService holdExpiryService;

    public EventService(EventRepository eventRepository,
                        HoldRepository holdRepository,
                        BookingRepository bookingRepository,
                        HoldExpiryService holdExpiryService) {
        this.eventRepository = eventRepository;
        this.holdRepository = holdRepository;
        this.bookingRepository = bookingRepository;
        this.holdExpiryService = holdExpiryService;
    }

    @Transactional
    public EventResponse createEvent(AuthenticatedUser organizer, CreateEventRequest req) {
        WorkshopEvent event = new WorkshopEvent(
                organizer.id(),
                organizer.name(),
                req.name().trim(),
                trimOrNull(req.description()),
                trimOrNull(req.instructor()),
                trimOrNull(req.location()),
                req.scheduledAt(),
                req.capacity(),
                Instant.now()
        );
        WorkshopEvent saved = eventRepository.save(event);
        return toResponse(saved);
    }

    @Transactional
    public EventResponse updateWorkshopCapacity(
            AuthenticatedUser organizer, String name, int capacity) {

        WorkshopEvent event = eventRepository
                .findFirstByNameAndOrganizerIdOrderByCreatedAtDesc(
                        name, organizer.id()
                )
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "EVENT_NOT_FOUND",
                        "Workshop not found."
                ));

        event.setCapacity(capacity);
        return toResponse(eventRepository.save(event));
    }

    public List<EventResponse> listEvents() {
        holdExpiryService.expireAllExpiredHolds();
        return eventRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    public EventResponse getEvent(Long eventId) {
        holdExpiryService.expireForEvent(eventId);
        WorkshopEvent event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "EVENT_NOT_FOUND", "Workshop event not found."));
        return toResponse(event);
    }

    @Transactional
    public ReconcileResponse reconcileEvent(Long eventId) {
        WorkshopEvent event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "EVENT_NOT_FOUND", "Workshop event not found."));
        holdExpiryService.expireForAlreadyLockedEvent(eventId, Instant.now());

        WorkshopEvent fresh = eventRepository.findById(eventId).orElse(event);
        int sumActiveHolds = (int) holdRepository.sumActiveSeatsByEventId(eventId);
        int sumConfirmedBookings = (int) bookingRepository.sumConfirmedSeatsByEventId(eventId);
        int available = fresh.getCapacity() - sumActiveHolds - sumConfirmedBookings;

        boolean reconciled = fresh.getHeldSeats() == sumActiveHolds
                && fresh.getConfirmedSeats() == sumConfirmedBookings
                && fresh.getAvailableSeats() == available
                && available >= 0;

        return new ReconcileResponse(
                fresh.getId(), fresh.getName(), fresh.getCapacity(),
                fresh.getHeldSeats(), sumActiveHolds,
                fresh.getConfirmedSeats(), sumConfirmedBookings,
                available, reconciled
        );
    }

    public EventResponse toResponse(WorkshopEvent e) {
        return new EventResponse(
                e.getId(), e.getName(), e.getDescription(),
                e.getInstructor(), e.getLocation(), e.getScheduledAt(),
                e.getOrganizerId(), e.getOrganizerName(), e.getCapacity(),
                e.getHeldSeats(), e.getConfirmedSeats(),
                e.getAvailableSeats(), e.getCreatedAt()
        );
    }

    private String trimOrNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
