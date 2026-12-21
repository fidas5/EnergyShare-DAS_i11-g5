package tn.esprit.energyshare.marketplace.service;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "marketplace.expiration.enabled", matchIfMissing = true)
public class MarketplaceExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(MarketplaceExpirationJob.class);
    private static final String LOCKS = "marketplace_locks";
    private static final String LOCK_ID = "expiration";

    private final MongoTemplate mongo;
    private final EnergyReservationService reservations;
    private final long leaseMillis;

    public MarketplaceExpirationJob(MongoTemplate mongo, EnergyReservationService reservations,
            @Value("${marketplace.expiration.lease-ms:120000}") long leaseMillis) {
        if (leaseMillis <= 0) {
            throw new IllegalArgumentException("Expiration lease must be positive");
        }
        this.mongo = mongo;
        this.reservations = reservations;
        this.leaseMillis = leaseMillis;
    }

    @Scheduled(fixedDelayString = "${marketplace.expiration.delay-ms:30000}")
    public void run() {
        String token = UUID.randomUUID().toString();
        long deadline = System.currentTimeMillis() + leaseMillis;
        if (!acquire(token, deadline)) {
            return;
        }
        try {
            LocalDateTime cutoff = LocalDateTime.now();
            // Process the two bulk updates first so a reservation backlog cannot starve them.
            if (System.currentTimeMillis() < deadline) {
                mongo.updateMulti(Query.query(Criteria.where("status").is(OfferStatus.ACTIVE)
                                .and("endTime").lte(cutoff)),
                        new Update().set("status", OfferStatus.EXPIRED).currentDate("updatedAt"),
                        EnergyOffer.class);
            }
            if (System.currentTimeMillis() < deadline) {
                mongo.updateMulti(Query.query(Criteria.where("status")
                                .in(RequestStatus.OPEN, RequestStatus.PARTIALLY_FULFILLED)
                                .and("endTime").lte(cutoff)),
                        new Update().set("status", RequestStatus.EXPIRED).currentDate("updatedAt"),
                        EnergyRequest.class);
            }
            if (System.currentTimeMillis() < deadline) {
                expireReservations(cutoff, deadline);
            }
        } finally {
            // An old worker must never release a lease acquired by a newer worker.
            mongo.remove(Query.query(Criteria.where("_id").is(LOCK_ID).and("token").is(token)), LOCKS);
        }
    }

    private boolean acquire(String token, long deadline) {
        Query free = Query.query(Criteria.where("_id").is(LOCK_ID).and("until").lte(new Date()));
        try {
            // The unique _id prevents concurrent upserts when an unexpired lease exists.
            return mongo.findAndModify(free, new Update().set("token", token).set("until", new Date(deadline)),
                    FindAndModifyOptions.options().upsert(true).returnNew(true),
                    Document.class, LOCKS) != null;
        } catch (DuplicateKeyException busy) {
            return false;
        }
    }

    private void expireReservations(LocalDateTime cutoff, long deadline) {
        Query due = Query.query(Criteria.where("status").is(ReservationStatus.PENDING)
                .and("expiresAt").lte(cutoff));
        due.fields().include("_id");
        due.cursorBatchSize(100);
        try (var stream = mongo.stream(due, EnergyReservation.class)) {
            var iterator = stream.iterator();
            while (System.currentTimeMillis() < deadline && iterator.hasNext()) {
                String id = iterator.next().getId();
                try {
                    // Separate Spring bean: one transaction per reservation, including restitution.
                    reservations.expireReservation(id);
                } catch (RuntimeException failure) {
                    log.warn("Could not expire reservation {}. Pending entries will be retried.", id, failure);
                }
            }
        }
    }
}
