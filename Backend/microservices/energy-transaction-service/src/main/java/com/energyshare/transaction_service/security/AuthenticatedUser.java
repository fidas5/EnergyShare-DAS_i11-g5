package com.energyshare.transaction_service.security;

public record AuthenticatedUser(
        String userId,
        //on va attendre l'integration avec household pour prendre le householdId
        boolean admin
) {
}