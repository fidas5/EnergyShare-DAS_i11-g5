package tn.esprit.energyshare.marketplace.repository;

import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface EnergyReservationRepository
        extends MongoRepository<EnergyReservation, String> {

    List<EnergyReservation> findByOfferId(String offerId);

    List<EnergyReservation> findBySellerHouseholdId(String sellerHouseholdId);

    List<EnergyReservation> findByRequestId(String requestId);

    boolean existsByOfferIdAndStatusIn(String offerId, List<ReservationStatus> statuses);

    boolean existsByRequestIdAndStatusIn(String requestId, List<ReservationStatus> statuses);

    List<EnergyReservation> findByBuyerHouseholdId(
            String buyerHouseholdId
    );
}
