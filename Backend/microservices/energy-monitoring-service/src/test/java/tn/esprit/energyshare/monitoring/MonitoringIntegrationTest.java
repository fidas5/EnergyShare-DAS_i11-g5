package tn.esprit.energyshare.monitoring;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.mockito.Mockito.when;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyBalanceRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import tn.esprit.energyshare.monitoring.service.HouseholdVerificationService;
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MonitoringIntegrationTest {
    @MockitoBean JwtDecoder decoder;
    @MockitoBean
    HouseholdVerificationService householdVerificationService;
    @Autowired MockMvc mvc;
    @Autowired EnergyReadingRepository readings;
    @Autowired EnergyBalanceRepository balances;

    private static final LocalDate DAY = LocalDate.of(2026, 5, 1);
    private static final String PATH = "/api/energy/readings";
    private static final String HOUSE = "/api/energy/households/h1";
    private static final String INTERNAL = "/api/internal/energy/surplus?householdId=h1"
            + "&startTime=2026-05-01T12:00:00&endTime=2026-05-02T00:00:00";

    @Test
    void bearerTokenUsesKeycloakRealmRoles() throws Exception {
        when(decoder.decode("fixture")).thenReturn(Jwt.withTokenValue("fixture").header("alg", "RS256")
                .subject("alice").claim("realm_access", java.util.Map.of("roles", java.util.List.of("USER")))
                .claim("household_id", "h1").build());
        mvc.perform(get(HOUSE + "/readings").header("Authorization", "Bearer fixture"))
                .andExpect(status().isOk());
        mvc.perform(delete(PATH + "/1").header("Authorization", "Bearer fixture"))
                .andExpect(status().isForbidden());
    }

    @Test
    void publicDocumentationIncludesBearerAndExcludesInternalEndpoint() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.components.securitySchemes.keycloak.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/internal/energy/surplus']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/energy/households/{householdId}/surplus'].get").exists());
    }

    private RequestPostProcessor user() {
        return jwt().jwt(j -> j.claim("household_id", "h1"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private RequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private String body(String date, int production) {
        return """
                {"householdId":" h1 ","readingDate":"%s","productionKwh":%d,"consumptionKwh":2}
                """.formatted(date, production);
    }

    @Test
    void updateMoveAndDeleteRefreshAllAffectedBalances() throws Exception {
        EnergyReading first = readings.save(new EnergyReading("h1", DAY, 10., 2.));
        EnergyBalance may = balances.save(new EnergyBalance("h1", DAY, DAY.plusDays(1), 10., 2., 8.));
        EnergyBalance secondDay = balances.save(new EnergyBalance("h1", DAY.plusDays(1), DAY.plusDays(1), 0., 0., 0.));

        mvc.perform(post(PATH).with(user()).contentType(MediaType.APPLICATION_JSON)
                .content(body("2026-05-02", 5))).andExpect(status().isCreated());
        assertThat(may.getSurplusKwh()).isEqualTo(11.);
        assertThat(secondDay.getSurplusKwh()).isEqualTo(3.);

        mvc.perform(put("/api/readings/" + first.getId()).with(user()).contentType(MediaType.APPLICATION_JSON)
                .content(body("2026-05-01", 1))).andExpect(status().isOk());
        assertThat(may.getSurplusKwh()).isEqualTo(2.);

        mvc.perform(put(PATH + "/" + first.getId()).with(user()).contentType(MediaType.APPLICATION_JSON)
                .content(body("2026-05-03", 12))).andExpect(status().isOk());
        assertThat(may.getSurplusKwh()).isEqualTo(3.);
        var second = readings.findByHouseholdIdOrderByReadingDateAsc("h1").get(0);
        mvc.perform(delete(PATH + "/" + second.getId()).with(admin())).andExpect(status().isNoContent());
        assertThat(balances.count()).isZero();
    }

    @Test
    void surplusUsesMeasuredTotalsAndExclusiveMidnight() throws Exception {
        mvc.perform(get(INTERNAL)).andExpect(status().isUnauthorized());
        mvc.perform(get(INTERNAL).header("X-Monitoring-Key", "test-only"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.surplusKwh").value(0));
        readings.save(new EnergyReading("h1", DAY, 12., 4.));
        readings.save(new EnergyReading("h1", DAY.plusDays(1), 1., 24.));
        readings.save(new EnergyReading("h2", DAY, 100., 0.));
        mvc.perform(get(INTERNAL).header("X-Monitoring-Key", "test-only"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.surplusKwh").value(8));
        mvc.perform(get(HOUSE + "/surplus?from=2026-05-01&to=2026-05-02").with(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.surplusKwh").value(0))
                .andExpect(jsonPath("$.basis").value("MANUAL_DECLARATION"));
    }

    @Test
    void routesEnforceAuthenticationAndHouseholdOwnership() throws Exception {
        var other = readings.save(new EnergyReading("h2", DAY, 20., 1.));
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
        mvc.perform(get(PATH).with(user())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(PATH + "/" + other.getId()).with(user())).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/" + other.getId()).with(admin())).andExpect(status().isOk());
        mvc.perform(delete("/api/readings/" + other.getId()).with(user())).andExpect(status().isForbidden());
        mvc.perform(get("/api/energy/households/h2/alerts").with(user())).andExpect(status().isForbidden());
        mvc.perform(get("/api/energy/households/h2/balances").with(user())).andExpect(status().isForbidden());
    }

    @Test
    void invalidRequestsHaveClientErrorCodes() throws Exception {
        mvc.perform(get(PATH + "/9999").with(user())).andExpect(status().isNotFound());
        mvc.perform(get(HOUSE + "/readings?from=2026-05-02&to=2026-05-01").with(user()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(HOUSE + "/readings?from=2026-05-01").with(user()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(HOUSE + "/readings").with(user())).andExpect(status().isOk());
        mvc.perform(post(PATH).with(user()).contentType(MediaType.APPLICATION_JSON)
                .content(body("2026-05-01", -1))).andExpect(status().isBadRequest());
        readings.save(new EnergyReading("h1", DAY, 2., 1.));
        mvc.perform(post(PATH).with(user()).contentType(MediaType.APPLICATION_JSON)
                .content(body("2026-05-01", 9))).andExpect(status().isConflict());
    }
}
