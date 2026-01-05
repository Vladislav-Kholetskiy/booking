package com.example.hotelbooking.hotel.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
        name = "rooms",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_room_hotel_number",
                        columnNames = {"hotel_id", "number"}
                )
        },
        indexes = {
                @Index(name = "idx_room_times_booked", columnList = "times_booked")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hotel_id", nullable = false)
    private Hotel hotel;

    @Column(nullable = false)
    private String number;

    /**
     * Операционная доступность (ремонт/вывод из эксплуатации).
     * НЕ используется для проверки занятости по датам.
     */
    @Column(nullable = false)
    private boolean available = true;

    /**
     * Количество бронирований (для равномерной загрузки).
     */
    @Column(name = "times_booked", nullable = false)
    private long timesBooked = 0;
}
