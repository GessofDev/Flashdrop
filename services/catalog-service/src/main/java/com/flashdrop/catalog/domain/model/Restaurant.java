package com.flashdrop.catalog.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.flashdrop.catalog.domain.valueobjects.Coordinates;

public class Restaurant {

    private Long id;
    private Long userId;
    private Long merchantId;
    private String name;
    private String address;
    private LocalDateTime createdAt;
    private boolean acceptingOrders;
    private List<OpeningHours> hours;
    private Coordinates coordinates;
    private BigDecimal deliveryRadiusKm;
    private LocalDateTime pausedUntil;
    private String pauseReason;

    public Restaurant(Long id, Long userId, String name, String address, LocalDateTime createdAt) {
        this(id, userId, name, address, createdAt, true, List.of(), null, null);
    }

    public Restaurant(Long id, Long userId, String name, String address, LocalDateTime createdAt,
                      boolean acceptingOrders, List<OpeningHours> hours) {
        this(id, userId, name, address, createdAt, acceptingOrders, hours, null, null);
    }

    public Restaurant(Long id, Long userId, String name, String address, LocalDateTime createdAt,
                      boolean acceptingOrders, List<OpeningHours> hours,
                      BigDecimal latitude, BigDecimal longitude) {
        this(id, userId, name, address, createdAt, acceptingOrders, hours, latitude, longitude, null);
    }

    public Restaurant(Long id, Long userId, String name, String address, LocalDateTime createdAt,
                      boolean acceptingOrders, List<OpeningHours> hours,
                      BigDecimal latitude, BigDecimal longitude, BigDecimal deliveryRadiusKm) {
        this(id, userId, null, name, address, createdAt, acceptingOrders, hours,
                latitude, longitude, deliveryRadiusKm);
    }

    public Restaurant(Long id, Long userId, Long merchantId, String name, String address, LocalDateTime createdAt,
                      boolean acceptingOrders, List<OpeningHours> hours,
                      BigDecimal latitude, BigDecimal longitude, BigDecimal deliveryRadiusKm) {
        this(id, userId, merchantId, name, address, createdAt, acceptingOrders, hours,
                latitude, longitude, deliveryRadiusKm, null, null);
    }

    public Restaurant(Long id, Long userId, Long merchantId, String name, String address, LocalDateTime createdAt,
                      boolean acceptingOrders, List<OpeningHours> hours,
                      BigDecimal latitude, BigDecimal longitude, BigDecimal deliveryRadiusKm,
                      LocalDateTime pausedUntil, String pauseReason) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre del restaurante es obligatorio");
        }

        this.id = id;
        this.userId = userId;
        this.merchantId = merchantId;
        this.name = name;
        this.address = address;
        this.createdAt = createdAt;
        this.acceptingOrders = acceptingOrders;
        this.hours = List.copyOf(hours);
        this.coordinates = Coordinates.ofNullable(latitude, longitude);
        this.deliveryRadiusKm = deliveryRadiusKm;
        this.pausedUntil = pausedUntil;
        this.pauseReason = pauseReason;
    }

    /**
     * El interruptor manda sobre el horario. Sin horario definido basta el
     * interruptor; con horario, el local atiende solo dentro de sus tramos.
     */
    public boolean isOpenAt(LocalDateTime moment) {
        if (!acceptingOrders || isPausedAt(moment)) {
            return false;
        }
        return hours.isEmpty() || hours.stream().anyMatch(tramo -> tramo.covers(moment));
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getMerchantId() {
        return merchantId;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public boolean isAcceptingOrders() {
        return acceptingOrders;
    }

    public List<OpeningHours> getHours() {
        return hours;
    }

    public BigDecimal getLatitude() {
        return coordinates == null ? null : coordinates.latitude();
    }

    public BigDecimal getLongitude() {
        return coordinates == null ? null : coordinates.longitude();
    }

    public BigDecimal getDeliveryRadiusKm() {
        return deliveryRadiusKm;
    }

    public boolean isPausedAt(LocalDateTime moment) {
        return pauseReason != null && (pausedUntil == null || moment.isBefore(pausedUntil));
    }

    public LocalDateTime getPausedUntil() { return pausedUntil; }

    public String getPauseReason() { return pauseReason; }

    public Restaurant withPause(LocalDateTime until, String reason) {
        return new Restaurant(id, userId, merchantId, name, address, createdAt, acceptingOrders,
                hours, getLatitude(), getLongitude(), deliveryRadiusKm, until, reason);
    }
}
