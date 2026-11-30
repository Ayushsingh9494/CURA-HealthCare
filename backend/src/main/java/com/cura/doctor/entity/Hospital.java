package com.cura.doctor.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * A hospital or clinic that doctors are affiliated with.
 *
 * <p>Location is stored as plain latitude/longitude for now; PostGIS geography
 * is deferred to the emergency module.
 */
@Entity
@Table(name = "hospitals")
public class Hospital {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String address;

    private Double latitude;

    private Double longitude;

    @Column(length = 20)
    private String phone;

    private String email;

    @Column(name = "emergency_capable", nullable = false)
    private boolean emergencyCapable;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Hospital() {
    }

    public Hospital(String name, String address) {
        this.name = name;
        this.address = address;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public boolean isEmergencyCapable() { return emergencyCapable; }
    public void setEmergencyCapable(boolean emergencyCapable) { this.emergencyCapable = emergencyCapable; }

    public Instant getCreatedAt() { return createdAt; }
}
