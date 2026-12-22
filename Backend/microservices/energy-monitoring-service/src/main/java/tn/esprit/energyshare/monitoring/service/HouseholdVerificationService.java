package tn.esprit.energyshare.monitoring.service;

import feign.FeignException;
import feign.RetryableException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.client.HouseholdClient;
import tn.esprit.energyshare.monitoring.dto.HouseholdResponseDTO;

@Service
public class HouseholdVerificationService {

    private final HouseholdClient householdClient;

    public HouseholdVerificationService(
            HouseholdClient householdClient) {
        this.householdClient = householdClient;
    }

    public void verifyHouseholdExists(String householdId) {

        // 1. Validate household ID
        if (householdId == null || householdId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Household ID is required"
            );
        }

        // 2. Validate numeric format
        String value = householdId.trim();

        if (!value.matches("[1-9][0-9]*")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Household ID must be a positive integer"
            );
        }

        // 3. Convert String to Long
        Long id;

        try {
            id = Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid household ID",
                    ex
            );
        }

        // 4. Call User Household Service through OpenFeign
        HouseholdResponseDTO household;

        try {

            household = householdClient.getHouseholdById(id);

        } catch (FeignException.NotFound ex) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Household not found: " + id,
                    ex
            );

        } catch (RetryableException
                 | FeignException.ServiceUnavailable
                 | FeignException.GatewayTimeout ex) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Household Service unavailable",
                    ex
            );

        } catch (FeignException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Household Service returned an error",
                    ex
            );
        }

        // 5. Validate the response
        if (household == null || !id.equals(household.id())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid response from Household Service"
            );
        }
    }
}