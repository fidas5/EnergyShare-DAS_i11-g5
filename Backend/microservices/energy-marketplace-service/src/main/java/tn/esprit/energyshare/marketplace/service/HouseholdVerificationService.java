package tn.esprit.energyshare.marketplace.service;

import feign.FeignException;
import feign.RetryableException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.energyshare.marketplace.client.HouseholdClient;
import tn.esprit.energyshare.marketplace.dto.HouseholdResponseDTO;

import java.math.BigDecimal;

@Service
public class HouseholdVerificationService {
    private final HouseholdClient client;

    public HouseholdVerificationService(HouseholdClient client) {
        this.client = client;
    }

    public void verifyBuyer(String householdId, String zone) {
        verifyParticipant(householdId, zone);
    }

    public void verifySeller(String householdId, String zone, BigDecimal price) {
        HouseholdResponseDTO seller = verifyParticipant(householdId, zone);
        if (!Boolean.TRUE.equals(seller.willingToShareSurplus())) {
            throw new IllegalStateException("Seller does not share energy surplus");
        }
        if (seller.minPricePerKwh() != null && price.compareTo(seller.minPricePerKwh()) < 0) {
            throw new IllegalStateException("Offer price is below the household minimum");
        }
    }

    private HouseholdResponseDTO verifyParticipant(String householdId, String zone) {
        String value = householdId == null ? "" : householdId.trim();
        if (!value.matches("[1-9][0-9]{0,18}")) {
            throw new IllegalArgumentException("Household ID must be a positive integer");
        }
        Long id;
        try {
            id = Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Household ID is out of range", ex);
        }

        HouseholdResponseDTO household;
        try {
            household = client.getHouseholdById(id);
        } catch (FeignException.NotFound ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Household not found: " + id, ex);
        } catch (RetryableException | FeignException.ServiceUnavailable | FeignException.GatewayTimeout ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Household service unavailable", ex);
        } catch (FeignException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Household service returned an error", ex);
        }

        if (household == null || !id.equals(household.id()) || household.city() == null
                || household.city().isBlank() || household.participationStatus() == null
                || household.participationStatus().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid response from Household");
        }
        if (!"ACTIVE".equals(household.participationStatus())) {
            throw new IllegalStateException("Household is not active");
        }
        if (!household.city().trim().equalsIgnoreCase(zone.trim())) {
            throw new IllegalStateException("Zone does not match household city");
        }
        return household;
    }
}
