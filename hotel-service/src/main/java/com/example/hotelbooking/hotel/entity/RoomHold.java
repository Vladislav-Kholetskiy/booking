package com.example.hotelbooking.hotel.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
        name = "room_holds",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_room_hold_room_request", columnNames = {"room_id", "request_id"})
        },
        indexes = {
                @Index(name = "idx_room_hold_room", columnList = "room_id"),
                @Index(name = "idx_room_hold_request", columnList = "request_id"),
                @Index(name = "idx_room_hold_status", columnList = "status")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "request_id", nullable = false, length = 100)
    private String requestId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RoomHoldStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
