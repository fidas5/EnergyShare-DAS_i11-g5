package tn.esprit.energyshare.marketplace.entity;

import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document(collection = "energy_reservations")
public class EnergyReservation {

    @Id
    private String id;

    private String sellerSubject;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getSellerSubject() { return sellerSubject; }
    public void setSellerSubject(String subject) { this.sellerSubject = subject; }

    private String buyerSubject;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getBuyerSubject() { return buyerSubject; }
    public void setBuyerSubject(String subject) { this.buyerSubject = subject; }

    private String offerId;
    private String requestId;
    private String buyerHouseholdId;
    private String sellerHouseholdId;
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal pricePerKwh;
    private Double reservedKwh;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
    private LocalDateTime resolvedAt;
    private ReservationStatus status;

    public EnergyReservation() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getOfferId() { return offerId; }
    public void setOfferId(String offerId) {
        this.offerId = offerId;
    }

    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getBuyerHouseholdId() {
        return buyerHouseholdId;
    }
    public void setBuyerHouseholdId(String buyerHouseholdId) {
        this.buyerHouseholdId = buyerHouseholdId;
    }

    public String getSellerHouseholdId() { return sellerHouseholdId; }
    public void setSellerHouseholdId(String sellerHouseholdId) {
        this.sellerHouseholdId = sellerHouseholdId;
    }

    public BigDecimal getPricePerKwh() { return pricePerKwh; }
    public void setPricePerKwh(BigDecimal pricePerKwh) {
        this.pricePerKwh = pricePerKwh;
    }

    public Double getReservedKwh() { return reservedKwh; }
    public void setReservedKwh(Double reservedKwh) {
        this.reservedKwh = reservedKwh;
    }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(LocalDateTime resolvedAt) { this.resolvedAt = resolvedAt; }

    public ReservationStatus getStatus() { return status; }
    public void setStatus(ReservationStatus status) {
        this.status = status;
    }
}

