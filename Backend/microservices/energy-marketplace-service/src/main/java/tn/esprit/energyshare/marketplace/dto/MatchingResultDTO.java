package tn.esprit.energyshare.marketplace.dto;

import java.util.List;

public record MatchingResultDTO(
        String requestId,
        Double requestedKwh,
        Double alreadyReservedKwh,
        Double remainingNeedKwh,
        Double proposedKwh,
        Double missingKwh,
        List<MatchingOfferDTO> matches
) {}
