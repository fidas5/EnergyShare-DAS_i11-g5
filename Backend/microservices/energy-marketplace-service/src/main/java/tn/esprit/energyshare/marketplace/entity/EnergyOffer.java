package tn.esprit.energyshare.marketplace.entity;



import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document(collection = "energy_offers")
public class EnergyOffer {

    @Id
    private String id;

    private String sellerSubject;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getSellerSubject() { return sellerSubject; }
    public void setSellerSubject(String subject) { this.sellerSubject = subject; }

    private String sellerHouseholdId;

    private Double quantityKwh;

    private Double remainingKwh;
    private double confirmedKwh;

    public double getConfirmedKwh() { return confirmedKwh; }

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal pricePerKwh;

    private String zone;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private OfferStatus status;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public EnergyOffer() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSellerHouseholdId() {
        return sellerHouseholdId;
    }

    public void setSellerHouseholdId(
            String sellerHouseholdId) {
        this.sellerHouseholdId = sellerHouseholdId;
    }

    public Double getQuantityKwh() {
        return quantityKwh;
    }

    public void setQuantityKwh(Double quantityKwh) {
        this.quantityKwh = quantityKwh;
    }

    public Double getRemainingKwh() {
        return remainingKwh;
    }

    public void setRemainingKwh(Double remainingKwh) {
        this.remainingKwh = remainingKwh;
    }

    public BigDecimal getPricePerKwh() {
        return pricePerKwh;
    }

    public void setPricePerKwh(BigDecimal pricePerKwh) {
        this.pricePerKwh = pricePerKwh;
    }

    public String getZone() {
        return zone;
    }

    public void setZone(String zone) {
        this.zone = zone;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public OfferStatus getStatus() {
        return status;
    }

    public void setStatus(OfferStatus status) {
        this.status = status;
    }
}
