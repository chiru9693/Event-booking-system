package com.workshop.booking.service;

import com.workshop.booking.domain.HoldStatus;
import com.workshop.booking.domain.SeatHold;
import com.workshop.booking.repository.EventRepository;
import com.workshop.booking.repository.HoldRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

@Service
public class HoldExpiryService {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryService.class);

    private final HoldRepository holdRepository;
    private final EventRepository eventRepository;
    private final TransactionTemplate transactionTemplate;

    public HoldExpiryService(HoldRepository holdRepository,
                             EventRepository eventRepository,
                             TransactionTemplate transactionTemplate) {
        this.holdRepository = holdRepository;
        this.eventRepository = eventRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Scheduled(fixedDelayString = "${app.sweeper-interval-ms:5000}")
    public void sweepExpiredHolds() {
        int released = expireAllExpiredHolds();
        if (released > 0) {
            log.info("Sweeper released {} expired held seat(s)", released);
        }
    }

    public int expireAllExpiredHolds() {
        Instant now = Instant.now();
        List<Long> eventIds = holdRepository.findEventIdsWithExpiredHolds(now);
        if (eventIds.isEmpty()) {
            return 0;
        }
        int totalReleased = 0;
        for (Long eventId : eventIds.stream().sorted().toList()) {
            totalReleased += expireForEvent(eventId);
        }
        return totalReleased;
    }

    public int expireForEvent(Long eventId) {
        if (holdRepository.findExpiredActiveHoldsForEvent(eventId, Instant.now()).isEmpty()) {
            return 0;
        }
        Integer released = transactionTemplate.execute(status -> {
            if (eventRepository.findByIdForUpdate(eventId).isEmpty()) {
                return 0;
            }
            return expireForAlreadyLockedEvent(eventId, Instant.now());
        });
        return released != null ? released : 0;
    }

    /**
     * Must ONLY be called inside an active transaction that already holds
     * a PESSIMISTIC_WRITE (FOR UPDATE) lock on the parent WorkshopEvent row.
     */
    public int expireForAlreadyLockedEvent(Long eventId, Instant now) {
        List<SeatHold> expired = holdRepository.findExpiredActiveHoldsForEvent(eventId, now);
        if (expired.isEmpty()) {
            return 0;
        }

        int seatsToRelease = 0;
        for (SeatHold hold : expired) {
            hold.setStatus(HoldStatus.EXPIRED);
            hold.setUpdatedAt(now);
            seatsToRelease += hold.getSeats();
        }
        holdRepository.saveAllAndFlush(expired);

        int updated = eventRepository.releaseHeldSeats(eventId, seatsToRelease);
        if (updated != 1) {
            throw new IllegalStateException("Failed to reconcile held_seats during expiry for event " + eventId);
        }
        return seatsToRelease;
    }
}
