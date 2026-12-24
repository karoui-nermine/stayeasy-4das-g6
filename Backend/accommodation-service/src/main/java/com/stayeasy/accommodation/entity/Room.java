package com.stayeasy.accommodation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Room {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String number;
    private String type;
    private Integer capacity;
    private BigDecimal price;
    private String status = "DISPONIBLE";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accommodation_id", nullable = false)
    private Accommodation accommodation;

    public Long getAccommodationId() {
        return accommodation != null ? accommodation.getId() : null;
    }

    public void setAccommodationId(Long accommodationId) {
        if (accommodationId == null) {
            this.accommodation = null;
            return;
        }
        Accommodation accommodation = new Accommodation();
        accommodation.setId(accommodationId);
        this.accommodation = accommodation;
    }
}
