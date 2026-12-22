package tn.esprit.energyshare.marketplace.service;

import tn.esprit.energyshare.marketplace.client.MonitoringClient;
import tn.esprit.energyshare.marketplace.dto.SurplusResponseDTO;

import feign.FeignException;
import feign.RetryableException;

import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;

@Service
public class MonitoringVerificationService {

    private final MonitoringClient monitoringClient;

    public MonitoringVerificationService(
            MonitoringClient monitoringClient) {
        this.monitoringClient = monitoringClient;
    }

    public SurplusResponseDTO verifySurplus(
            String sellerHouseholdId,
            double quantityKwh,
            LocalDateTime startTime,
            LocalDateTime endTime) {

        if (sellerHouseholdId == null
                || sellerHouseholdId.isBlank()
                || !Double.isFinite(quantityKwh)
                || quantityKwh <= 0
                || startTime == null
                || endTime == null
                || !startTime.isBefore(endTime)) {

            throw new IllegalArgumentException(
                    "Invalid surplus verification parameters");
        }

        SurplusResponseDTO response;

        try {
            response = monitoringClient.getSurplus(
                    sellerHouseholdId,
                    startTime,
                    endTime
            );
        } catch (FeignException.NotFound ex) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No monitoring data for this household",
                    ex
            );
        } catch (RetryableException | FeignException.ServiceUnavailable ex) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Energy Monitoring Service unavailable",
                    ex
            );
        } catch (FeignException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Monitoring Service returned an error",
                    ex
            );
        }

        if (response == null
                || response.surplusKwh() == null
                || !sellerHouseholdId.equals(response.householdId())
                || !startTime.equals(response.startTime()) || !endTime.equals(response.endTime())
                || !Double.isFinite(response.surplusKwh())
                || response.surplusKwh() < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid surplus response from Monitoring");
        }

        if (response.surplusKwh() < quantityKwh) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient energy surplus. Available: "
                            + response.surplusKwh() + " kWh");
        }

        return response;
    }
}
