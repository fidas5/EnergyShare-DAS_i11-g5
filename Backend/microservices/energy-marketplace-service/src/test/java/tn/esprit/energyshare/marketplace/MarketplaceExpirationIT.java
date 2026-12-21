package tn.esprit.energyshare.marketplace;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;
import tn.esprit.energyshare.marketplace.service.MarketplaceExpirationJob;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "EXPIRATION_TEST_PORT", matches = "[0-9]+")
class MarketplaceExpirationIT extends MarketplaceMongoTest {
    @Configuration
    @EnableScheduling
    static class Scheduling {}

    private EnergyOffer offer(MongoTemplate mongo, OfferStatus status, LocalDateTime end) {
        var offer = new EnergyOffer();
        offer.setStatus(status);
        offer.setEndTime(end);
        offer.setQuantityKwh(10.0);
        offer.setRemainingKwh(6.0);
        return mongo.insert(offer);
    }

    private EnergyRequest request(MongoTemplate mongo, RequestStatus status, LocalDateTime end) {
        var request = new EnergyRequest();
        request.setEndTime(end);
        request.setStatus(status);
        request.setReservedKwh(4.0);
        return mongo.insert(request);
    }

    private EnergyReservation hold(MongoTemplate mongo, EnergyOffer offer, String requestId,
            ReservationStatus status, LocalDateTime expires) {
        var r = new EnergyReservation();
        r.setOfferId(offer.getId());
        r.setRequestId(requestId);
        r.setReservedKwh(4.0);
        r.setStatus(status);
        r.setExpiresAt(expires);
        return mongo.insert(r);
    }

    @Test
    void schedulerProcessesNewlyDueReservationsWithoutManualTrigger() throws Exception {
        try (var ctx = instance(Scheduling.class, MarketplaceExpirationJob.class)) {
            var mongo = ctx.getBean(MongoTemplate.class);
            var offer = offer(mongo, OfferStatus.ACTIVE, future);
            var r = hold(mongo, offer, null, ReservationStatus.PENDING, LocalDateTime.now().plusSeconds(1));
            long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < timeout
                    && mongo.findById(r.getId(), EnergyReservation.class).getStatus() == ReservationStatus.PENDING) {
                Thread.sleep(100);
            }
            var result = mongo.findById(r.getId(), EnergyReservation.class);
            assertEquals(ReservationStatus.EXPIRED, result.getStatus());
            assertFalse(result.getResolvedAt().isBefore(result.getExpiresAt()));
            assertEquals(10.0, mongo.findById(offer.getId(), EnergyOffer.class).getRemainingKwh());
        }
    }

    @Test
    void twoInstancesShareLeaseAndRestoreOnlyOnce() throws Exception {
        try (var a = instance(); var b = instance()) {
            var mongo = a.getBean(MongoTemplate.class);
            var offer = offer(mongo, OfferStatus.ACTIVE, future);
            var request = request(mongo, RequestStatus.FULFILLED, future);
            var due = hold(mongo, offer, request.getId(), ReservationStatus.PENDING, past);
            var entered = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var paused = mock(EnergyReservationService.class);
            when(paused.expireReservation(due.getId())).thenAnswer(call -> {
                entered.countDown();
                assertTrue(release.await(15, TimeUnit.SECONDS));
                return a.getBean(EnergyReservationService.class).expireReservation(due.getId());
            });
            var first = new MarketplaceExpirationJob(mongo, paused, 60000);
            var second = new MarketplaceExpirationJob(b.getBean(MongoTemplate.class),
                    b.getBean(EnergyReservationService.class), 60000);
            var executor = Executors.newSingleThreadExecutor();
            try {
                var run = executor.submit(first::run);
                assertTrue(entered.await(15, TimeUnit.SECONDS));
                second.run();
                assertEquals(ReservationStatus.PENDING, mongo.findById(due.getId(), EnergyReservation.class).getStatus());
                release.countDown();
                run.get(15, TimeUnit.SECONDS);
                second.run();
                assertEquals(ReservationStatus.EXPIRED, mongo.findById(due.getId(), EnergyReservation.class).getStatus());
                assertEquals(10.0, mongo.findById(offer.getId(), EnergyOffer.class).getRemainingKwh());
                var restored = mongo.findById(request.getId(), EnergyRequest.class);
                assertEquals(RequestStatus.OPEN, restored.getStatus());
                assertEquals(0.0, restored.getReservedKwh());
            } finally {
                release.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void abandonedLeaseAndFailedRestitutionDoNotBlockOtherDocuments() {
        try (var ctx = instance()) {
            var mongo = ctx.getBean(MongoTemplate.class);
            mongo.getCollection("marketplace_locks").insertOne(new Document("_id", "expiration")
                    .append("token", "abandoned").append("until", new Date(0)));
            var brokenOffer = offer(mongo, OfferStatus.ACTIVE, future);
            var broken = hold(mongo, brokenOffer, "missing", ReservationStatus.PENDING, past);
            var ended = offer(mongo, OfferStatus.ACTIVE, past);
            var req = request(mongo, RequestStatus.PARTIALLY_FULFILLED, past);
            var due = hold(mongo, ended, req.getId(), ReservationStatus.PENDING, past);
            var completed = offer(mongo, OfferStatus.COMPLETED, past);
            var cancelled = request(mongo, RequestStatus.CANCELLED, past);
            var fulfilled = request(mongo, RequestStatus.FULFILLED, past);
            var open = request(mongo, RequestStatus.OPEN, past);
            var confirmed = hold(mongo, completed, null, ReservationStatus.CONFIRMED, past);
            var pending = hold(mongo, brokenOffer, null, ReservationStatus.PENDING, future);

            new MarketplaceExpirationJob(mongo, ctx.getBean(EnergyReservationService.class), 60000).run();

            assertEquals(ReservationStatus.PENDING, mongo.findById(broken.getId(), EnergyReservation.class).getStatus());
            assertEquals(6.0, mongo.findById(brokenOffer.getId(), EnergyOffer.class).getRemainingKwh());
            assertEquals(OfferStatus.ACTIVE, mongo.findById(brokenOffer.getId(), EnergyOffer.class).getStatus());
            assertEquals(ReservationStatus.EXPIRED, mongo.findById(due.getId(), EnergyReservation.class).getStatus());
            assertEquals(OfferStatus.EXPIRED, mongo.findById(ended.getId(), EnergyOffer.class).getStatus());
            assertEquals(RequestStatus.EXPIRED, mongo.findById(req.getId(), EnergyRequest.class).getStatus());
            assertEquals(RequestStatus.EXPIRED, mongo.findById(open.getId(), EnergyRequest.class).getStatus());
            assertEquals(OfferStatus.COMPLETED, mongo.findById(completed.getId(), EnergyOffer.class).getStatus());
            assertEquals(RequestStatus.CANCELLED, mongo.findById(cancelled.getId(), EnergyRequest.class).getStatus());
            assertEquals(RequestStatus.FULFILLED, mongo.findById(fulfilled.getId(), EnergyRequest.class).getStatus());
            assertEquals(ReservationStatus.CONFIRMED, mongo.findById(confirmed.getId(), EnergyReservation.class).getStatus());
            assertEquals(ReservationStatus.PENDING, mongo.findById(pending.getId(), EnergyReservation.class).getStatus());
        }
    }
}
