package com.workshop.booking.repository;

import com.workshop.booking.domain.SeatHold;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface HoldRepository extends JpaRepository<SeatHold, Long> {

    List<SeatHold> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("SELECT h FROM SeatHold h WHERE h.eventId = :eventId " +
           "AND h.status = com.workshop.booking.domain.HoldStatus.ACTIVE " +
           "AND h.expiresAt <= :now")
    List<SeatHold> findExpiredActiveHoldsForEvent(@Param("eventId") Long eventId, @Param("now") Instant now);

    @Query("SELECT DISTINCT h.eventId FROM SeatHold h " +
           "WHERE h.status = com.workshop.booking.domain.HoldStatus.ACTIVE " +
           "AND h.expiresAt <= :now")
    List<Long> findEventIdsWithExpiredHolds(@Param("now") Instant now);

    @Query("SELECT COALESCE(SUM(h.seats), 0) FROM SeatHold h " +
           "WHERE h.eventId = :eventId AND h.status = com.workshop.booking.domain.HoldStatus.ACTIVE")
    long sumActiveSeatsByEventId(@Param("eventId") Long eventId);
}
