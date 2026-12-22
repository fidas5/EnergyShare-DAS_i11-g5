package tn.esprit.energyshare.marketplace;

import tn.esprit.energyshare.marketplace.service.HouseholdVerificationService;

import com.mongodb.client.result.UpdateResult;
import org.junit.jupiter.api.Test;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;
import org.springframework.data.auditing.AuditingHandler;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import tn.esprit.energyshare.marketplace.dto.CreateReservationRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class MarketplaceModelTest {
    @Test
    void auditingPreservesCreationTimeOnModification() {
        var context = new MongoMappingContext();
        context.setSimpleTypeHolder(MongoCustomConversions.create(adapter -> {}).getSimpleTypeHolder());
        context.afterPropertiesSet();
        var audit = AuditingHandler.from(context);
        var created = LocalDateTime.of(2026, 1, 1, 12, 0);
        audit.setDateTimeProvider(() -> Optional.of(created));
        var offer = audit.markCreated(new EnergyOffer());
        var request = audit.markCreated(new EnergyRequest());
        assertEquals(created, offer.getUpdatedAt());
        assertEquals(created, request.getUpdatedAt());

        var modified = created.plusHours(1);
        audit.setDateTimeProvider(() -> Optional.of(modified));
        audit.markModified(offer);
        audit.markModified(request);
        assertEquals(created, offer.getCreatedAt());
        assertEquals(created, request.getCreatedAt());
        assertEquals(modified, offer.getUpdatedAt());
        assertEquals(modified, request.getUpdatedAt());
    }

    @Test
    void reservationCopiesSellerAndPriceFromOffer() {
        var mongo = mock(MongoTemplate.class);
        var repository = mock(EnergyReservationRepository.class);
        var service = new EnergyReservationService(repository, mongo, mock(EnergyOfferService.class), mock(HouseholdVerificationService.class));
        var offer = new EnergyOffer();
        offer.setSellerHouseholdId("seller");
        offer.setId("offer");
        offer.setQuantityKwh(4.0);
        offer.setRemainingKwh(4.0);
        offer.setZone("Ariana");
        offer.setPricePerKwh(new BigDecimal("0.300"));
        offer.setStatus(OfferStatus.ACTIVE);
        offer.setStartTime(LocalDateTime.now());
        offer.setEndTime(offer.getStartTime().plusHours(2));
        when(mongo.findById("offer", EnergyOffer.class)).thenReturn(offer);
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(EnergyOffer.class)))
                .thenReturn(UpdateResult.acknowledged(1, 1L, null));
        when(repository.save(any(EnergyReservation.class))).thenAnswer(call -> call.getArgument(0));

        var reservation = service.createReservation(
                new CreateReservationRequest("offer", null, "buyer", 2.0));
        assertEquals("seller", reservation.getSellerHouseholdId());
        assertEquals(new BigDecimal("0.300"), reservation.getPricePerKwh());
    }
}
