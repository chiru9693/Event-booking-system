package com.workshop.booking.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.time.Instant;

@Entity
@Table(name = "seat_holds", indexes = {
        @Index(name = "idx_seat_holds_event_status_exp", columnList = "event_id, status, expires_at"),
        @Index(name = "idx_seat_holds_user_created", columnList = "user_id, created_at")
})
@Check(constraints = "seats >= 1")
public class SeatHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private int seats;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HoldStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SeatHold() {
    }

    public SeatHold(Long eventId, Long userId, int seats, HoldStatus status, Instant expiresAt, Instant now) {
        this.eventId = eventId;
        this.userId = userId;
        this.seats = seats;
        this.status = status;
        this.expiresAt = expiresAt;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getEventId() {
        return eventId;
    }

    public Long getUserId() {
        return userId;
    }

    public int getSeats() {
        return seats;
    }

    public HoldStatus getStatus() {
        return status;
    }

    public void setStatus(HoldStatus status) {
        this.status = status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
