package tn.esprit.energyshare.marketplace;

import tn.esprit.energyshare.marketplace.service.HouseholdVerificationService;

import com.mongodb.client.result.UpdateResult;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tn.esprit.energyshare.marketplace.controller.EnergyReservationController;
import tn.esprit.energyshare.marketplace.controller.ReservationDemoController;
import tn.esprit.energyshare.marketplace.dto.CreateReservationRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.exception.GlobalExceptionHandler;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EnergyReservationLifecycleTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final EnergyReservationRepository repository = mock(EnergyReservationRepository.class);
    private final EnergyReservationService service = new EnergyReservationService(repository, mongo, mock(EnergyOfferService.class), mock(HouseholdVerificationService.class));
    private final LocalDateTime now = LocalDateTime.now();
    private final EnergyReservation reservation = new EnergyReservation();
    private final EnergyOffer offer = new EnergyOffer();
    private final EnergyRequest request = new EnergyRequest();
    private final UpdateResult changed = UpdateResult.acknowledged(1, 1L, null);
    private static final String BASE = "/api/reservations";
    private static final String ITEM = BASE + "/r1";
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(new EnergyReservationController(service),
                        new ReservationDemoController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        offer.setId("o1");
        offer.setSellerHouseholdId("seller");
        offer.setPricePerKwh(new BigDecimal("0.30"));
        offer.setZone("Ariana");
        offer.setQuantityKwh(10.0);
        offer.setRemainingKwh(6.0);
        offer.setStartTime(now.minusHours(1));
        offer.setEndTime(now.plusHours(1));
        offer.setStatus(OfferStatus.ACTIVE);
        request.setId("d1");
        request.setZone("Ariana");
        request.setBuyerHouseholdId("buyer");
        request.setMaxPrice(offer.getPricePerKwh());
        request.setStartTime(now);
        request.setEndTime(now.plusMinutes(10));
        request.setRequestedKwh(10.0);
        request.setReservedKwh(4.0);
        request.setStatus(RequestStatus.PARTIALLY_FULFILLED);
        reservation.setId("r1");
        reservation.setOfferId("o1");
        reservation.setReservedKwh(4.0);
        reservation.setStatus(ReservationStatus.PENDING);
        reservation.setExpiresAt(now.plusMinutes(10));
        reservation.setBuyerHouseholdId("buyer");
        reservation.setSellerHouseholdId("seller");
        reservation.setPricePerKwh(offer.getPricePerKwh());
        when(repository.findById("r1")).thenReturn(Optional.of(reservation));
        when(repository.save(any(EnergyReservation.class))).thenAnswer(call -> call.getArgument(0));
        when(mongo.findById("o1", EnergyOffer.class)).thenReturn(offer);
        when(mongo.findById("d1", EnergyRequest.class)).thenReturn(request);
        when(mongo.updateFirst(any(Query.class), any(Update.class), any(Class.class))).thenReturn(changed);
    }

    @Test
    void demoRouteIsNotRegisteredByDefault() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("test");
            context.register(ReservationDemoController.class);
            context.refresh();
            assertTrue(context.getBeansOfType(ReservationDemoController.class).isEmpty());
        }
    }

    @Test
    void createFromMatchingCapsDeadlineAtRequestEnd() {
        var r = service.createReservation(new CreateReservationRequest("o1", "d1", "buyer", 6.0));
        assertEquals(request.getEndTime(), r.getExpiresAt());
        assertEquals(ReservationStatus.PENDING, r.getStatus());
        assertNull(r.getResolvedAt());
        verify(mongo).updateFirst(any(Query.class), argThat((Update u) ->
                new Document("reservedKwh", 10.0).append("status", RequestStatus.FULFILLED)
                        .equals(u.getUpdateObject().get("$set"))),
                eq(EnergyRequest.class));
    }

    @Test
    void directReservationRespectsConfiguredDurationAndOfferDeadline() {
        var dto = new CreateReservationRequest("o1", null, "buyer", 2.0);
        var normal = service.createReservation(dto);
        assertEquals(normal.getCreatedAt().plusMinutes(30), normal.getExpiresAt());
        ReflectionTestUtils.setField(service, "ttlMinutes", 1L);
        var demo = service.createReservation(dto);
        assertEquals(demo.getCreatedAt().plusMinutes(1), demo.getExpiresAt());
        offer.setEndTime(now.plusSeconds(45));
        assertEquals(offer.getEndTime(), service.createReservation(dto).getExpiresAt());
    }

    @Test
    void rejectOwnOfferAndExcessiveQuantity() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("""
                {"offerId":"o1","buyerHouseholdId":"seller","reservedKwh":2}
                """)).andExpect(status().isBadRequest());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("""
                {"offerId":"o1","requestId":"d1","buyerHouseholdId":"buyer","reservedKwh":7}
                """)).andExpect(status().isConflict());
        verify(repository, never()).save(any());
    }

    @Test
    void readHistoryAndTransactionSnapshot() throws Exception {
        var history = List.of(reservation);
        when(repository.findAll()).thenReturn(history);
        when(repository.findByBuyerHouseholdId("buyer")).thenReturn(history);
        when(repository.findBySellerHouseholdId("seller")).thenReturn(history);
        when(repository.findByOfferId("o1")).thenReturn(history);
        when(repository.findByRequestId("d1")).thenReturn(history);
        for (String suffix : List.of("", "/household/buyer", "/seller/seller", "/offer/o1", "/request/d1")) {
            mvc.perform(get(BASE + suffix)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("r1"));
        }
        mvc.perform(get(ITEM + "/transaction")).andExpect(status().isOk())
                .andExpect(jsonPath("$.energyKwh").value(4.0))
                .andExpect(jsonPath("$.pricePerKwh").value(0.30))
                .andExpect(jsonPath("$.sellerHouseholdId").value("seller"));
        mvc.perform(get(BASE + "/missing")).andExpect(status().isNotFound());
    }

    private void confirmedOffer(double confirmed, double remaining) {
        ReflectionTestUtils.setField(offer, "confirmedKwh", confirmed);
        offer.setRemainingKwh(remaining);
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(EnergyOffer.class))).thenReturn(offer);
    }

    @Test
    void confirmOnceWithoutDeductingAgain() throws Exception {
        confirmedOffer(4, 6);
        for (int i = 0; i < 2; i++) {
            mvc.perform(patch(ITEM + "/confirm")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"))
                    .andExpect(jsonPath("$.resolvedAt").exists());
        }
        verify(mongo).findAndModify(any(Query.class), argThat((Update u) ->
                        !u.modifies("remainingKwh") && u.getUpdateObject().get("$inc", Document.class)
                                .equals(new Document("confirmedKwh", 4.0))),
                any(FindAndModifyOptions.class), eq(EnergyOffer.class));
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(EnergyOffer.class));
        mvc.perform(delete(ITEM)).andExpect(status().isConflict());
        mvc.perform(get(ITEM + "/transaction")).andExpect(status().isConflict());
    }

    @Test
    void closeOnlyFullyConfirmedOffer() {
        confirmedOffer(10, 0);
        service.confirmReservation("r1");
        verify(mongo).updateFirst(any(Query.class), argThat((Update u) ->
                u.getUpdateObject().get("$set", Document.class).get("status") == OfferStatus.COMPLETED),
                eq(EnergyOffer.class));
    }

    @Test
    void fullyHeldOfferWithOtherPendingReservationsStaysActive() {
        confirmedOffer(4, 0);
        service.confirmReservation("r1");
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(EnergyOffer.class));
    }

    @Test
    void repeatedCancellationRestoresEnergyOnlyOnce() throws Exception {
        reservation.setRequestId("d1");
        mvc.perform(delete(ITEM)).andExpect(status().isNoContent());
        mvc.perform(delete(ITEM)).andExpect(status().isNoContent());
        mvc.perform(get(ITEM)).andExpect(jsonPath("$.status").value("CANCELLED"));
        verify(mongo).updateFirst(any(Query.class), argThat((Update u) ->
                new Document("remainingKwh", 10.0).equals(u.getUpdateObject().get("$set"))),
                eq(EnergyOffer.class));
        verifyRequestBalance(0.0, RequestStatus.OPEN);
    }

    private void verifyRequestBalance(double quantity, RequestStatus status) {
        verify(mongo).updateFirst(any(Query.class), argThat((Update u) ->
                new Document("reservedKwh", quantity).append("status", status)
                        .equals(u.getUpdateObject().get("$set"))),
                eq(EnergyRequest.class));
    }

    @Test
    void expiryReleasesOnlyThisReservation() throws Exception {
        reservation.setRequestId("d1");
        request.setReservedKwh(10.0);
        request.setStatus(RequestStatus.FULFILLED);
        mvc.perform(patch(ITEM + "/expire")).andExpect(status().isConflict());
        reservation.setExpiresAt(now.minusMinutes(1));
        mvc.perform(patch(ITEM + "/confirm")).andExpect(status().isConflict());
        mvc.perform(delete(ITEM)).andExpect(status().isConflict());
        mvc.perform(get(ITEM + "/transaction")).andExpect(status().isConflict());
        for (int i = 0; i < 2; i++) {
            mvc.perform(patch(ITEM + "/expire")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("EXPIRED"));
        }
        verifyRequestBalance(6.0, RequestStatus.PARTIALLY_FULFILLED);
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(EnergyOffer.class));
    }

    @Test
    void expiredRequestIsNotReopened() {
        reservation.setRequestId("d1");
        reservation.setExpiresAt(now.minusMinutes(1));
        request.setEndTime(now.minusMinutes(1));
        service.expireReservation("r1");
        verifyRequestBalance(0.0, RequestStatus.EXPIRED);
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = {"CANCELLED", "EXPIRED"})
    void releasedReservationsCannotBeConfirmed(ReservationStatus status) throws Exception {
        reservation.setStatus(status);
        mvc.perform(patch(ITEM + "/confirm")).andExpect(status().isConflict());
        verifyNoInteractions(mongo);
    }

    @Test
    void concurrentTransitionDoesNotReturnEnergyTwice() throws Exception {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(EnergyReservation.class)))
                .thenReturn(UpdateResult.acknowledged(0, 0L, null));
        mvc.perform(delete(ITEM)).andExpect(status().isConflict());
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(EnergyOffer.class));
    }
}
