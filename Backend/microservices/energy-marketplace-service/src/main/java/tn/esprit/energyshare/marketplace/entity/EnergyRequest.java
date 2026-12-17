package tn.esprit.energyshare.marketplace.entity;



import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document(collection = "energy_requests")
public class EnergyRequest {

    @Id
    private String id;

    private String buyerHouseholdId;
    private Double requestedKwh;
    private Double reservedKwh = 0.0;
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal maxPrice;
    private String zone;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private RequestStatus status;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public EnergyRequest() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getBuyerHouseholdId() { return buyerHouseholdId; }
    public void setBuyerHouseholdId(String buyerHouseholdId) {
        this.buyerHouseholdId = buyerHouseholdId;
    }

    public Double getRequestedKwh() { return requestedKwh; }
    public void setRequestedKwh(Double requestedKwh) {
        this.requestedKwh = requestedKwh;
    }

    public BigDecimal getMaxPrice() { return maxPrice; }
    public void setMaxPrice(BigDecimal maxPrice) {
        this.maxPrice = maxPrice;
    }

    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }

    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public RequestStatus getStatus() { return status; }
    public void setStatus(RequestStatus status) {
        this.status = status;
    }

    public Double getReservedKwh() {
        return reservedKwh;
    }

    public void setReservedKwh(Double reservedKwh) {
        this.reservedKwh = reservedKwh;
    }
}
