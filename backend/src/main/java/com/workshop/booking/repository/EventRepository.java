
package com.workshop.booking.repository;

import com.workshop.booking.domain.WorkshopEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EventRepository extends JpaRepository<WorkshopEvent, Long> {

    List<WorkshopEvent> findAllByOrderByCreatedAtDesc();

    Optional<WorkshopEvent> findFirstByNameAndOrganizerIdOrderByCreatedAtDesc(
            String name, Long organizerId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM WorkshopEvent e WHERE e.id = :eventId")
    Optional<WorkshopEvent> findByIdForUpdate(@Param("eventId") Long eventId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE WorkshopEvent e SET e.heldSeats = e.heldSeats + :seats " +
           "WHERE e.id = :eventId AND (e.heldSeats + e.confirmedSeats + :seats) <= e.capacity")
    int reserveHeldSeats(@Param("eventId") Long eventId, @Param("seats") int seats);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE WorkshopEvent e SET e.heldSeats = e.heldSeats - :seats " +
           "WHERE e.id = :eventId AND e.heldSeats >= :seats")
    int releaseHeldSeats(@Param("eventId") Long eventId, @Param("seats") int seats);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE WorkshopEvent e SET e.heldSeats = e.heldSeats - :seats, e.confirmedSeats = e.confirmedSeats + :seats " +
           "WHERE e.id = :eventId AND e.heldSeats >= :seats AND (e.heldSeats + e.confirmedSeats) <= e.capacity")
    int confirmHeldSeats(@Param("eventId") Long eventId, @Param("seats") int seats);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE WorkshopEvent e SET e.confirmedSeats = e.confirmedSeats - :seats " +
           "WHERE e.id = :eventId AND e.confirmedSeats >= :seats")
    int releaseConfirmedSeats(@Param("eventId") Long eventId, @Param("seats") int seats);
}
