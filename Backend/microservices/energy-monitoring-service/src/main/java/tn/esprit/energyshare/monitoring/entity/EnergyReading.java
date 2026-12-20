package tn.esprit.energyshare.monitoring.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "energy_readings", uniqueConstraints = {
        @UniqueConstraint(name = "uq_energy_reading_household_date",
                columnNames = {"household_id", "reading_date"})
})
public class EnergyReading {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, length = 100)
    private String householdId;

    @Column(name = "reading_date", nullable = false)
    private LocalDate readingDate;

    @Column(name = "production_kwh", nullable = false)
    private Double productionKwh;

    @Column(name = "consumption_kwh", nullable = false)
    private Double consumptionKwh;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected EnergyReading() {
    }

    public EnergyReading(String householdId, LocalDate readingDate,
                         Double productionKwh, Double consumptionKwh) {
        this.householdId = householdId;
        this.readingDate = readingDate;
        this.productionKwh = productionKwh;
        this.consumptionKwh = consumptionKwh;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public LocalDate getReadingDate() {
        return readingDate;
    }

    public void setReadingDate(LocalDate readingDate) {
        this.readingDate = readingDate;
    }

    public Double getProductionKwh() {
        return productionKwh;
    }

    public void setProductionKwh(Double productionKwh) {
        this.productionKwh = productionKwh;
    }

    public Double getConsumptionKwh() {
        return consumptionKwh;
    }

    public void setConsumptionKwh(Double consumptionKwh) {
        this.consumptionKwh = consumptionKwh;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
