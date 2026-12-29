package tn.esprit.energyshare.marketplace;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import tn.esprit.energyshare.marketplace.controller.EnergyReservationController;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReservationAccessTest {
    @Configuration
    @EnableMethodSecurity
    static class MethodSecurity {}

    private final EnergyReservationService service = mock(EnergyReservationService.class);
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final EnergyReservationController controller;

    ReservationAccessTest() {
        context.register(MethodSecurity.class);
        context.registerBean(EnergyReservationController.class, () -> new EnergyReservationController(service));
        context.refresh();
        controller = context.getBean(EnergyReservationController.class);
    }

    @AfterEach void cleanup() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test void adminWithoutHouseholdReadsAll() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("admin", null, "ROLE_ADMIN", "ROLE_USER"));
        var rows = List.of(new EnergyReservation(), new EnergyReservation());
        when(service.getAll()).thenReturn(rows);
        assertEquals(rows, controller.getAll().getBody());
    }

    @Test void userCannotReadAll() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("user", null, "ROLE_USER"));
        assertThrows(AccessDeniedException.class, controller::getAll);
        verifyNoInteractions(service);
    }
}
