package com.workshop.booking.repository;

import com.workshop.booking.domain.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Optional<Booking> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    Optional<Booking> findByHoldId(Long holdId);

    List<Booking> findByUserIdOrderByConfirmedAtDesc(Long userId);

    @Query("SELECT COALESCE(SUM(b.seats), 0) FROM Booking b " +
           "WHERE b.eventId = :eventId AND b.status = com.workshop.booking.domain.BookingStatus.CONFIRMED")
    long sumConfirmedSeatsByEventId(@Param("eventId") Long eventId);
}
