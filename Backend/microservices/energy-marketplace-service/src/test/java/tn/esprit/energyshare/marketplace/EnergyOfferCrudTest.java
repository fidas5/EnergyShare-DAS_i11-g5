package tn.esprit.energyshare.marketplace;

import tn.esprit.energyshare.marketplace.service.HouseholdVerificationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tn.esprit.energyshare.marketplace.controller.EnergyOfferController;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.exception.GlobalExceptionHandler;
import tn.esprit.energyshare.marketplace.repository.EnergyOfferRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;
import tn.esprit.energyshare.marketplace.service.MonitoringVerificationService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EnergyOfferCrudTest {
    private final EnergyOfferRepository offers = mock(EnergyOfferRepository.class);
    private final EnergyReservationRepository reservations = mock(EnergyReservationRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final MonitoringVerificationService monitoring = mock(MonitoringVerificationService.class);
    private final EnergyOffer offer = new EnergyOffer();
    private final LocalDateTime start = LocalDateTime.now().plusDays(1).toLocalDate().atTime(8, 0);
    private final LocalDateTime end = start.plusHours(3);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var service = new EnergyOfferService(offers, reservations, mongo, monitoring, mock(HouseholdVerificationService.class));
        mvc = MockMvcBuilders.standaloneSetup(new EnergyOfferController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        offer.setId("abc");
        offer.setSellerHouseholdId("seller");
        offer.setQuantityKwh(10.0);
        offer.setRemainingKwh(10.0);
        offer.setPricePerKwh(new BigDecimal("0.300"));
        offer.setZone("Ariana");
        offer.setStartTime(start);
        offer.setEndTime(end);
        offer.setStatus(OfferStatus.ACTIVE);
        when(offers.findById("abc")).thenReturn(Optional.of(offer));
    }

    private String body(boolean create) {
        return """
                {%s"quantityKwh":6,"pricePerKwh":0.25,"zone":"Ariana",
                 "startTime":"%s","endTime":"%s"}
                """.formatted(create ? "\"sellerHouseholdId\":\"seller\"," : "", start, end);
    }

    @Test
    void createChecksSurplusAndSetsInitialAvailability() throws Exception {
        when(offers.save(any(EnergyOffer.class))).thenAnswer(call -> call.getArgument(0));
        mvc.perform(post("/api/offers").contentType(MediaType.APPLICATION_JSON).content(body(true)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.remainingKwh").value(6.0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        verify(monitoring).verifySurplus("seller", 6, start, end);
    }

    @Test
    void splitsEnergyAcrossDaysWithoutCountingMidnightTwice() {
        var service = new EnergyOfferService(offers, reservations, mongo, monitoring, mock(HouseholdVerificationService.class));
        var midnight = start.toLocalDate().plusDays(1).atStartOfDay();
        service.createOffer(new tn.esprit.energyshare.marketplace.dto.CreateOfferRequest(
                "seller", 6.0, BigDecimal.ONE, "Ariana", midnight.minusHours(1), midnight.plusHours(2)));
        verify(monitoring).verifySurplus("seller", 2, midnight.minusHours(1), midnight);
        verify(monitoring).verifySurplus("seller", 4, midnight, midnight.plusHours(2));
        verifyNoMoreInteractions(monitoring);
    }

    @Test
    void rejectsUnstorablePricesAndSubMillisecondPeriodsBeforeMonitoring() throws Exception {
        for (String json : List.of(body(true).replace("0.25", "123456789012345678901234567890123456"),
                body(true).replace(start.toString(), start + ":00.000001"))) {
            mvc.perform(post("/api/offers").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        }
        verifyNoInteractions(monitoring, mongo);
    }

    @Test
    void mongoWriteConflictReturns409WithoutExposingDatabaseDetails() throws Exception {
        when(offers.save(any(EnergyOffer.class))).thenThrow(new org.springframework.dao.DataAccessResourceFailureException(
                "internal", new com.mongodb.MongoException(112, "WriteConflict")));
        mvc.perform(post("/api/offers").contentType(MediaType.APPLICATION_JSON).content(body(true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Concurrent change. Refresh availability and retry."));
    }

    @Test
    void cancelledOfferRemainsInHistory() throws Exception {
        offer.setStatus(OfferStatus.CANCELLED);
        when(offers.findBySellerHouseholdId("seller")).thenReturn(List.of(offer));
        when(offers.findAll()).thenReturn(List.of(offer));
        mvc.perform(get("/api/offers/household/seller")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
        mvc.perform(get("/api/offers")).andExpect(jsonPath("$[0].id").value("abc"));
        mvc.perform(get("/api/offers/abc")).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(delete("/api/offers/abc")).andExpect(status().isConflict());
    }

    @Test
    void availableFiltersByZonePriceRemainingQuantityAndPeriod() throws Exception {
        offer.setRemainingKwh(4.0);
        when(offers.findByStatusAndEndTimeAfterAndRemainingKwhGreaterThan(
                eq(OfferStatus.ACTIVE), any(LocalDateTime.class), eq(0.0))).thenReturn(List.of(offer));
        String path = "/api/offers/available";
        mvc.perform(get(path).param("zone", "ariana").param("maxPrice", "0.3")
                .param("minQuantityKwh", "4").param("startTime", start.toString())
                .param("endTime", end.toString())).andExpect(jsonPath("$[0].id").value("abc"));
        for (String filter : List.of("zone=Tunis", "maxPrice=0.29", "minQuantityKwh=5",
                "startTime=" + start + "&endTime=" + end.plusHours(1))) {
            mvc.perform(get(path + "?" + filter)).andExpect(status().isOk())
                    .andExpect(content().string("[]"));
        }
        mvc.perform(get(path).param("startTime", start.toString())).andExpect(status().isBadRequest());
        mvc.perform(get(path).param("minQuantityKwh", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void cancelChangesOnlyStatusAndTimestamp() throws Exception {
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(EnergyOffer.class))).thenReturn(offer);
        mvc.perform(delete("/api/offers/abc")).andExpect(status().isNoContent());
        verify(mongo).findAndModify(any(Query.class), argThat((Update u) ->
                u.modifies("status") && u.modifies("updatedAt") && !u.modifies("remainingKwh")
                && u.getUpdateObject().get("$set", org.bson.Document.class).get("status") == OfferStatus.CANCELLED),
                any(FindAndModifyOptions.class), eq(EnergyOffer.class));
        verify(offers, never()).deleteById(anyString());
    }

    @Test
    void updateRechecksAvailabilityAfterMonitoring() throws Exception {
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(EnergyOffer.class))).thenAnswer(call -> {
            Query query = call.getArgument(0);
            Update update = call.getArgument(1);
            assertEquals(10.0, query.getQueryObject().get("remainingKwh"));
            var fields = update.getUpdateObject().get("$set", org.bson.Document.class);
            assertEquals(6.0, fields.get("remainingKwh"));
            assertEquals(6.0, fields.get("quantityKwh"));
            return offer;
        }).thenReturn(null);
        mvc.perform(put("/api/offers/abc").contentType(MediaType.APPLICATION_JSON).content(body(false)))
                .andExpect(status().isOk());
        verify(monitoring).verifySurplus("seller", 6, start, end);
        mvc.perform(put("/api/offers/abc").contentType(MediaType.APPLICATION_JSON).content(body(false)))
                .andExpect(status().isConflict());
    }

    @Test
    void reservedOffersCannotBeChanged() throws Exception {
        when(reservations.existsByOfferIdAndStatusIn("abc",
                List.of(ReservationStatus.PENDING, ReservationStatus.CONFIRMED))).thenReturn(true);
        mvc.perform(delete("/api/offers/abc")).andExpect(status().isConflict());
        mvc.perform(put("/api/offers/abc").contentType(MediaType.APPLICATION_JSON).content(body(false)))
                .andExpect(status().isConflict());
        verifyNoInteractions(mongo, monitoring);
    }

    @Test
    void rejectExpiredPartiallyReservedAndMissingOffers() throws Exception {
        mvc.perform(delete("/api/offers/missing")).andExpect(status().isNotFound());
        offer.setRemainingKwh(3.0);
        mvc.perform(delete("/api/offers/abc")).andExpect(status().isConflict());
        offer.setRemainingKwh(10.0);
        offer.setEndTime(LocalDateTime.now().minusHours(1));
        mvc.perform(delete("/api/offers/abc")).andExpect(status().isConflict());
        verifyNoInteractions(mongo);
    }
}
