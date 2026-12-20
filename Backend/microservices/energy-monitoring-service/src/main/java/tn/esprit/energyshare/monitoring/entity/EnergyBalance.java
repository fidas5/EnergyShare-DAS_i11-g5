package tn.esprit.energyshare.monitoring.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;

@Entity
@Table(name = "energy_balances", uniqueConstraints = {
        @UniqueConstraint(name = "uq_balance_household_period",
                columnNames = {"household_id", "period_start", "period_end"})
})
public class EnergyBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, length = 100)
    private String householdId;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "total_production_kwh", nullable = false)
    private Double totalProductionKwh;

    @Column(name = "total_consumption_kwh", nullable = false)
    private Double totalConsumptionKwh;

    @Column(name = "surplus_kwh", nullable = false)
    private Double surplusKwh;

    protected EnergyBalance() {
    }

    public EnergyBalance(String householdId, LocalDate periodStart,
                         LocalDate periodEnd, Double totalProductionKwh,
                         Double totalConsumptionKwh, Double surplusKwh) {
        this.householdId = householdId;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.totalProductionKwh = totalProductionKwh;
        this.totalConsumptionKwh = totalConsumptionKwh;
        this.surplusKwh = surplusKwh;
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

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(LocalDate periodStart) {
        this.periodStart = periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(LocalDate periodEnd) {
        this.periodEnd = periodEnd;
    }

    public Double getTotalProductionKwh() {
        return totalProductionKwh;
    }

    public void setTotalProductionKwh(Double totalProductionKwh) {
        this.totalProductionKwh = totalProductionKwh;
    }

    public Double getTotalConsumptionKwh() {
        return totalConsumptionKwh;
    }

    public void setTotalConsumptionKwh(Double totalConsumptionKwh) {
        this.totalConsumptionKwh = totalConsumptionKwh;
    }

    public Double getSurplusKwh() {
        return surplusKwh;
    }

    public void setSurplusKwh(Double surplusKwh) {
        this.surplusKwh = surplusKwh;
    }
}
