
package com.workshop.booking.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.time.Instant;

@Entity
@Table(name = "events")
@Check(constraints = "capacity >= 1 AND held_seats >= 0 AND confirmed_seats >= 0 AND (held_seats + confirmed_seats) <= capacity")
public class WorkshopEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organizer_id", nullable = false)
    private Long organizerId;

    @Column(name = "organizer_name", nullable = false, length = 120)
    private String organizerName;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 2000)
    private String description;

    @Column(length = 120)
    private String instructor;

    @Column(length = 200)
    private String location;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(nullable = false)
    private int capacity;

    @Column(name = "held_seats", nullable = false)
    private int heldSeats;

    @Column(name = "confirmed_seats", nullable = false)
    private int confirmedSeats;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkshopEvent() {
    }

    public WorkshopEvent(Long organizerId, String organizerName, String name,
                         String description, String instructor, String location,
                         Instant scheduledAt, int capacity, Instant createdAt) {
        this.organizerId = organizerId;
        this.organizerName = organizerName;
        this.name = name;
        this.description = description;
        this.instructor = instructor;
        this.location = location;
        this.scheduledAt = scheduledAt;
        this.capacity = capacity;
        this.heldSeats = 0;
        this.confirmedSeats = 0;
        this.createdAt = createdAt;
    }

    public int getAvailableSeats() {
        return capacity - heldSeats - confirmedSeats;
    }

    public Long getId() {
        return id;
    }

    public Long getOrganizerId() {
        return organizerId;
    }

    public String getOrganizerName() {
        return organizerName;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getInstructor() {
        return instructor;
    }

    public String getLocation() {
        return location;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        if (capacity < 1 || capacity < heldSeats + confirmedSeats) {
            throw new IllegalArgumentException(
                "Capacity cannot be less than occupied seats."
            );
        }
        this.capacity = capacity;
    }

    public int getHeldSeats() {
        return heldSeats;
    }

    public int getConfirmedSeats() {
        return confirmedSeats;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
