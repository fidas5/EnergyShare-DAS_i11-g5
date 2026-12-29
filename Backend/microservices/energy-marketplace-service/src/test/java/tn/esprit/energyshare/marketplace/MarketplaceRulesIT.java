package tn.esprit.energyshare.marketplace;

import com.mongodb.MongoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.energyshare.marketplace.dto.*;
import tn.esprit.energyshare.marketplace.entity.*;
import tn.esprit.energyshare.marketplace.enums.*;
import tn.esprit.energyshare.marketplace.service.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "EXPIRATION_TEST_PORT", matches = "[0-9]+")
class MarketplaceRulesIT extends MarketplaceMongoTest {

    @TestConfiguration
    @Import({EnergyRequestService.class, EnergyMatchingService.class})
    static class Services {}

    private final LocalDateTime start = LocalDateTime.now().plusDays(1).toLocalDate().atTime(8, 0);
    private final LocalDateTime end = start.plusHours(2);

    private CreateOfferRequest offer(String seller, double kwh, String price) {
        return new CreateOfferRequest(seller, kwh, new BigDecimal(price), "Ariana", start, end);
    }

    private CreateRequestDTO need(String buyer, double kwh) {
        return new CreateRequestDTO(buyer, kwh, new BigDecimal("0.35"), " ariana ", start, end);
    }

    @Test
    void overlappingCapacityExcludesReplacementAndCancelledOffers() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var first = offers.createOffer(offer("seller", 3, "0.3"));
            var second = offers.createOffer(offer("seller", 2, "0.3"));
            var update = new UpdateOfferRequest(2.0, BigDecimal.ONE, "Ariana", start, end);
            offers.updateOffer(second.getId(), update);
            assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                    offers.updateOffer(first.getId(), new UpdateOfferRequest(4.0, BigDecimal.ONE,
                            "Ariana", start.plusMinutes(30), end.plusHours(1)))).getStatusCode().value());
            assertEquals(3, offers.getOfferById(first.getId()).getQuantityKwh());
            offers.cancelOffer(second.getId());
            offers.createOffer(offer("seller", 2, "0.3"));
            assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                    offers.createOffer(new CreateOfferRequest("seller", 1.0, BigDecimal.ONE,
                            "Tunis", end, end.plusHours(1)))).getStatusCode().value());
            offers.createOffer(new CreateOfferRequest("seller", 5.0, BigDecimal.ONE,
                    "Tunis", start.plusDays(1), end.plusDays(1)));
            offers.createOffer(offer("different", 5, "0.3"));
            assertEquals(5, offers.getAllOffers().size());
        }
    }

    @Test
    void expiredOfferOnlyConsumesItsConfirmedEnergy() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var original = offers.createOffer(offer("seller", 5, "0.3"));
            var mongo = ctx.getBean(MongoTemplate.class);
            mongo.updateFirst(org.springframework.data.mongodb.core.query.Query.query(
                    org.springframework.data.mongodb.core.query.Criteria.where("_id").is(original.getId())),
                    new org.springframework.data.mongodb.core.query.Update().set("status", OfferStatus.EXPIRED)
                            .set("confirmedKwh", 2.0).set("remainingKwh", 3.0), EnergyOffer.class);
            offers.createOffer(offer("seller", 3, "0.3"));
            assertThrows(ResponseStatusException.class, () -> offers.createOffer(offer("seller", 1, "0.3")));
        }
    }

    @Test
    void refundRestoresSoldEnergyOnceAndReopensTheOffer() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var reservations = ctx.getBean(EnergyReservationService.class);
            var listing = offers.createOffer(offer("seller", 5, "0.3"));
            var reservation = reservations.createReservation(
                    new CreateReservationRequest(listing.getId(), null, "buyer", 5.0));
            reservations.confirmReservation(reservation.getId());
            assertEquals(OfferStatus.COMPLETED, offers.getOfferById(listing.getId()).getStatus());
            assertThrows(IllegalStateException.class, () -> reservations.cancelReservation(reservation.getId()));
            reservations.cancelFromTransaction(reservation.getId());
            reservations.cancelFromTransaction(reservation.getId());
            var restored = offers.getOfferById(listing.getId());
            assertEquals(OfferStatus.ACTIVE, restored.getStatus());
            assertEquals(5.0, restored.getRemainingKwh());
            assertEquals(0.0, restored.getConfirmedKwh());
        }
    }

    @Test
    void reservedAndSoldEnergyStillCounts() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var service = ctx.getBean(EnergyReservationService.class);
            var o = offers.createOffer(offer("seller", 5, "0.3"));
            var r = service.createReservation(new CreateReservationRequest(o.getId(), null, "buyer", 5.0));
            assertThrows(ResponseStatusException.class, () -> offers.createOffer(offer("seller", 1, "0.3")));
            service.confirmReservation(r.getId());
            assertEquals(OfferStatus.COMPLETED, offers.getOfferById(o.getId()).getStatus());
            assertThrows(ResponseStatusException.class, () -> offers.createOffer(offer("seller", 1, "0.3")));
        }
    }

    @Test
    void matchingFiltersSortsAndRechecksAtReservation() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var requests = ctx.getBean(EnergyRequestService.class);
            var matching = ctx.getBean(EnergyMatchingService.class);
            var service = ctx.getBean(EnergyReservationService.class);
            var request = requests.createRequest(need("buyer", 4));
            String id = request.getId();
            assertTrue(matching.findMatchingOffers(id).matches().isEmpty());
            offers.createOffer(offer("buyer", 5, "0.01"));
            offers.createOffer(offer("costly", 5, "0.36"));
            offers.createOffer(new CreateOfferRequest("wrongZone", 5.0, BigDecimal.TEN.movePointLeft(2),
                    "Tunis", start, end));
            offers.createOffer(new CreateOfferRequest("late", 5.0, new BigDecimal("0.15"),
                    "Ariana", start.plusMinutes(1), end));
            var high = offers.createOffer(offer("high", 2, "0.35"));
            var low = offers.createOffer(offer("low", 1, "0.2"));
            var partial = matching.findMatchingOffers(id);
            assertFalse(partial.fullyCovered());
            assertEquals(1, partial.missingKwh());
            assertEquals(0, partial.estimatedTotal().compareTo(new BigDecimal("0.90")));
            assertEquals(List.of(low.getId(), high.getId()),
                    partial.matches().stream().map(MatchingOfferDTO::offerId).toList());
            var mid = offers.createOffer(offer("mid", 2, "0.25"));
            var full = matching.findMatchingOffers(id);
            assertTrue(full.fullyCovered());
            assertEquals(1, full.matches().get(2).suggestedKwh());
            assertEquals(0, full.estimatedTotal().compareTo(new BigDecimal("1.05")));
            offers.updateOffer(mid.getId(), new UpdateOfferRequest(2.0,
                    new BigDecimal("0.50"), "Ariana", start, end));
            assertThrows(IllegalStateException.class, () -> service.createReservation(
                    new CreateReservationRequest(mid.getId(), id, "buyer", 1.0)));
            assertEquals(0, requests.getRequestById(id).getReservedKwh());
        }
    }

    @Test
    void matchingBreaksPriceTiesByIdAndOnlyPricesTheUncoveredPart() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var requests = ctx.getBean(EnergyRequestService.class);
            var matching = ctx.getBean(EnergyMatchingService.class);
            var service = ctx.getBean(EnergyReservationService.class);
            var a = offers.createOffer(offer("first", 2, "0.30"));
            var b = offers.createOffer(offer("second", 2, "0.300"));
            var held = offers.createOffer(offer("third", 1, "0.10"));
            String id = requests.createRequest(need("buyer", 4)).getId();
            service.createReservation(new CreateReservationRequest(held.getId(), id, "buyer", 1.0));
            var result = matching.findMatchingOffers(id);
            assertEquals(3, result.proposedKwh());
            assertEquals(0, result.estimatedTotal().compareTo(new BigDecimal("0.90")));
            assertEquals(List.of(a.getId(), b.getId()).stream().sorted().toList(),
                    result.matches().stream().map(MatchingOfferDTO::offerId).toList());
        }
    }

    @Test
    void reducedSurplusRollsBackReservationAndRequest() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var requests = ctx.getBean(EnergyRequestService.class);
            var service = ctx.getBean(EnergyReservationService.class);
            String offer = offers.createOffer(offer("seller", 5, "0.2")).getId();
            String id = requests.createRequest(need("buyer", 5)).getId();
            surplusKwh = 3;
            assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                    service.createReservation(new CreateReservationRequest(offer, id, "buyer", 5.0)))
                    .getStatusCode().value());
            assertEquals(5, offers.getOfferById(offer).getRemainingKwh());
            assertEquals(0, requests.getRequestById(id).getReservedKwh());
            assertEquals(RequestStatus.OPEN, requests.getRequestById(id).getStatus());
            assertTrue(service.getAll().isEmpty());
        }
    }

    @Test
    void decimalReservationsAndCancellationDoNotLeavePhantomStock() {
        try (var ctx = instance(Services.class)) {
            var offers = ctx.getBean(EnergyOfferService.class);
            var requests = ctx.getBean(EnergyRequestService.class);
            var matching = ctx.getBean(EnergyMatchingService.class);
            var service = ctx.getBean(EnergyReservationService.class);
            String offer = offers.createOffer(offer("seller", 0.3, "0.2")).getId();
            String id = requests.createRequest(need("buyer", 0.3)).getId();
            var a = service.createReservation(new CreateReservationRequest(offer, id, "buyer", 0.1));
            assertEquals(0.2, matching.findMatchingOffers(id).remainingNeedKwh());
            var b = service.createReservation(new CreateReservationRequest(offer, id, "buyer", 0.2));
            assertEquals(0, offers.getOfferById(offer).getRemainingKwh());
            assertEquals(RequestStatus.FULFILLED, requests.getRequestById(id).getStatus());
            service.cancelReservation(a.getId());
            service.cancelReservation(b.getId());
            assertEquals(0.3, offers.getOfferById(offer).getRemainingKwh());
            assertEquals(0, requests.getRequestById(id).getReservedKwh());
        }
    }

    @Test
    void concurrentBuyersCannotOverbookOrLeaveAnOrphanRequestBalance() throws Exception {
        try (var a = instance(Services.class); var b = instance(Services.class)) {
            var offers = a.getBean(EnergyOfferService.class);
            var requests = a.getBean(EnergyRequestService.class);
            String offer = offers.createOffer(offer("seller", 5, "0.3")).getId();
            String first = requests.createRequest(need("buyer1", 4)).getId();
            String second = requests.createRequest(need("buyer2", 4)).getId();
            a.getBean(MongoTemplate.class).createCollection(EnergyReservation.class);
            race(() -> a.getBean(EnergyReservationService.class).createReservation(
                            new CreateReservationRequest(offer, first, "buyer1", 4.0)),
                    () -> b.getBean(EnergyReservationService.class).createReservation(
                            new CreateReservationRequest(offer, second, "buyer2", 4.0)));
            assertEquals(1, offers.getOfferById(offer).getRemainingKwh());
            assertEquals(1, a.getBean(EnergyReservationService.class).getByOffer(offer).size());
            assertEquals(4, requests.getRequestById(first).getReservedKwh()
                    + requests.getRequestById(second).getReservedKwh());
        }
    }

    @Test
    void concurrentPublicationsDoNotExceedSellerSurplus() throws Exception {
        try (var a = instance(Services.class); var b = instance(Services.class)) {
            var offers = a.getBean(EnergyOfferService.class);
            offers.createOffer(offer("seller", 1, "0.20"));
            race(() -> offers.createOffer(offer("seller", 3, "0.20")),
                    () -> b.getBean(EnergyOfferService.class).createOffer(offer("seller", 3, "0.20")));
            assertEquals(2, offers.getAllOffers().size());
        }
    }

    private void race(Runnable first, Runnable second) throws Exception {
        var gate = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> attempt(first, gate));
            var b = pool.submit(() -> attempt(second, gate));
            assertNotEquals(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean attempt(Runnable operation, CyclicBarrier gate) throws Exception {
        gate.await(10, TimeUnit.SECONDS);
        try {
            operation.run();
            return true;
        } catch (ResponseStatusException e) {
            assertEquals(409, e.getStatusCode().value());
        } catch (IllegalStateException conflict) {
            assertTrue(conflict.getMessage().contains("not available"));
        } catch (RuntimeException failure) {
            Throwable cause = failure;
            while (cause != null && !(cause instanceof MongoException)) {
                cause = cause.getCause();
            }
            if (!(cause instanceof MongoException mongo) || mongo.getCode() != 112) {
                throw failure;
            }
        }
        return false;
    }
}
