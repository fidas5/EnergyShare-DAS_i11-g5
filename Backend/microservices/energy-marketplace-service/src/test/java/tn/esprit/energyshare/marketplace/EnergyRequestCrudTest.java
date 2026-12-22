package tn.esprit.energyshare.marketplace;

import tn.esprit.energyshare.marketplace.service.HouseholdVerificationService;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tn.esprit.energyshare.marketplace.controller.EnergyRequestController;
import tn.esprit.energyshare.marketplace.dto.CreateReservationRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.exception.GlobalExceptionHandler;
import tn.esprit.energyshare.marketplace.repository.EnergyRequestRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;
import tn.esprit.energyshare.marketplace.service.EnergyRequestService;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EnergyRequestCrudTest {
    private final EnergyRequestRepository requests = mock(EnergyRequestRepository.class);
    private final EnergyReservationRepository reservations = mock(EnergyReservationRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final EnergyRequest request = new EnergyRequest();
    private final LocalDateTime start = LocalDateTime.now().plusDays(1).withNano(0);
    private final LocalDateTime end = start.plusHours(2);
    private final String path = "/api/requests";
    private final String item = path + "/r1";
    private final String body = """
            {"requestedKwh":8,"maxPrice":0.35,"zone":" Ariana ",
             "startTime":"%s","endTime":"%s"}
            """.formatted(start, end);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var service = new EnergyRequestService(requests, reservations, mongo, mock(HouseholdVerificationService.class));
        mvc = MockMvcBuilders.standaloneSetup(new EnergyRequestController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        request.setId("r1");
        request.setBuyerHouseholdId("buyer");
        request.setRequestedKwh(10.0);
        request.setMaxPrice(new BigDecimal("0.30"));
        request.setZone("Ariana");
        request.setStartTime(start);
        request.setEndTime(end);
        request.setStatus(RequestStatus.OPEN);
        when(requests.findById("r1")).thenReturn(Optional.of(request));
    }

    @Test
    void createInitializesAnOpenRequest() throws Exception {
        when(requests.save(any(EnergyRequest.class))).thenAnswer(call -> call.getArgument(0));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"buyerHouseholdId\":\"buyer\"," + body.substring(1)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.reservedKwh").value(0.0))
                .andExpect(jsonPath("$.zone").value("Ariana"));
    }

    @Test
    void validateRequiredFieldsAndPeriod() throws Exception {
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        for (String invalid : List.of(body.replace(":8,", ":0,"), body.replace("0.35", "-1"),
                body.replace("Ariana", ""), body.replace(end.toString(), start.toString()))) {
            mvc.perform(put(item).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(mongo);
    }

    @Test
    void availableUsesUncoveredQuantityAndIncludesPartialRequests() throws Exception {
        request.setReservedKwh(6.0);
        request.setStatus(RequestStatus.PARTIALLY_FULFILLED);
        when(requests.findByStatusInAndEndTimeAfter(
                eq(List.of(RequestStatus.OPEN, RequestStatus.PARTIALLY_FULFILLED)),
                any(LocalDateTime.class))).thenReturn(List.of(request));
        String available = path + "/available";
        mvc.perform(get(available).param("zone", "ariana").param("minRemainingKwh", "4"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("r1"));
        mvc.perform(get(available).param("minRemainingKwh", "5")).andExpect(content().string("[]"));
        mvc.perform(get(available).param("zone", "Tunis")).andExpect(content().string("[]"));
        mvc.perform(get(available).param("minRemainingKwh", "-1")).andExpect(status().isBadRequest());
        request.setReservedKwh(10.0);
        mvc.perform(get(available)).andExpect(content().string("[]"));
    }

    @Test
    void putOnlyReplacesEditableFields() throws Exception {
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(EnergyRequest.class))).thenAnswer(call -> {
            Query query = call.getArgument(0);
            Update update = call.getArgument(1);
            assertEquals(RequestStatus.OPEN, query.getQueryObject().get("status"));
            assertEquals(0.0, query.getQueryObject().get("reservedKwh"));
            assertTrue(query.getQueryObject().containsKey("updatedAt"));
            assertTrue(query.getQueryObject().containsKey("endTime"));
            assertTrue(update.modifies("updatedAt"));
            assertEquals(new Document("requestedKwh", 8.0).append("maxPrice", new BigDecimal("0.35"))
                    .append("zone", "Ariana").append("startTime", start).append("endTime", end),
                    update.getUpdateObject().get("$set"));
            request.setRequestedKwh(8.0);
            return request;
        });
        mvc.perform(put(item).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.requestedKwh").value(8.0))
                .andExpect(jsonPath("$.buyerHouseholdId").value("buyer"));
    }

    @Test
    void cancelPreservesHistory() throws Exception {
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(EnergyRequest.class))).thenAnswer(call -> {
            Update update = call.getArgument(1);
            assertEquals(new Document("status", RequestStatus.CANCELLED), update.getUpdateObject().get("$set"));
            request.setStatus(RequestStatus.CANCELLED);
            return request;
        });
        when(requests.findAll()).thenReturn(List.of(request));
        when(requests.findByBuyerHouseholdId("buyer")).thenReturn(List.of(request));
        mvc.perform(delete(item)).andExpect(status().isNoContent());
        mvc.perform(get(item)).andExpect(jsonPath("$.status").value("CANCELLED"));
        for (String url : List.of(path, path + "/household/buyer")) {
            mvc.perform(get(url)).andExpect(jsonPath("$[0].status").value("CANCELLED"));
        }
        verify(requests, never()).deleteById(anyString());
    }

    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = "OPEN", mode = EnumSource.Mode.EXCLUDE)
    void onlyOpenRequestsCanChange(RequestStatus status) throws Exception {
        request.setStatus(status);
        assertBlocked();
    }

    @Test
    void blockReservedEnergyOrLinkedReservationsEvenWithInconsistentStatus() throws Exception {
        request.setReservedKwh(2.0);
        assertBlocked();
        request.setReservedKwh(0.0);
        when(reservations.existsByRequestIdAndStatusIn("r1",
                List.of(ReservationStatus.PENDING, ReservationStatus.CONFIRMED))).thenReturn(true);
        assertBlocked();
    }

    private void assertBlocked() throws Exception {
        mvc.perform(put(item).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        mvc.perform(delete(item)).andExpect(status().isConflict());
        verifyNoInteractions(mongo);
    }

    @Test
    void missingOrConcurrentlyChangedRequest() throws Exception {
        mvc.perform(delete(path + "/missing")).andExpect(status().isNotFound());
        // No document matches the conditional update after another write.
        mvc.perform(delete(item)).andExpect(status().isConflict());
        verify(mongo).findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(EnergyRequest.class));
    }

    @Test
    void expiredPeriodBlocksEditingAndDirectReservationBeforeScheduledExpiration() throws Exception {
        request.setStartTime(start.minusDays(2));
        request.setEndTime(end.minusDays(2));
        assertBlocked();
        EnergyOffer offer = new EnergyOffer();
        offer.setSellerHouseholdId("seller");
        offer.setQuantityKwh(4.0);
        offer.setRemainingKwh(4.0);
        offer.setStatus(OfferStatus.ACTIVE);
        offer.setStartTime(request.getStartTime());
        offer.setEndTime(end);
        offer.setZone("Ariana");
        offer.setPricePerKwh(request.getMaxPrice());
        when(mongo.findById("o1", EnergyOffer.class)).thenReturn(offer);
        when(mongo.findById("r1", EnergyRequest.class)).thenReturn(request);
        var service = new EnergyReservationService(reservations, mongo, mock(EnergyOfferService.class), mock(HouseholdVerificationService.class));
        var error = assertThrows(IllegalStateException.class, () -> service.createReservation(
                new CreateReservationRequest("o1", "r1", "buyer", 1.0)));
        assertEquals("Request period has expired", error.getMessage());
    }
}
