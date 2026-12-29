package tn.esprit.energyshare.marketplace.config;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;
import tn.esprit.energyshare.marketplace.service.EnergyRequestService;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

@Component
public class MarketAccess {
    private final EnergyOfferService offers;
    private final EnergyRequestService requests;
    private final EnergyReservationService reservations;

    public MarketAccess(EnergyOfferService offers, EnergyRequestService requests,
                        EnergyReservationService reservations) {
        this.offers = offers;
        this.requests = requests;
        this.reservations = reservations;
    }

    private static JwtAuthenticationToken token() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth instanceof JwtAuthenticationToken jwt && jwt.isAuthenticated() ? jwt : null;
    }

    public static String subject() {
        var jwt = token();
        return jwt == null ? null : jwt.getToken().getSubject();
    }

    private boolean admin() {
        var jwt = token();
        return jwt != null && jwt.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    // Publishing and reserving must identify the actual participant, even for admins.
    public boolean member(String id) {
        var jwt = token();
        Object claim = jwt == null ? null : jwt.getToken().getClaim("household_id");
        return claim != null && id != null && id.trim().matches("[1-9][0-9]*")
                && id.trim().equals(claim.toString().trim());
    }

    public boolean household(String id) {
        return admin() || member(id);
    }

    public boolean offer(String id) {
        return admin() || member(offers.getOfferById(id).getSellerHouseholdId());
    }

    public boolean request(String id) {
        return admin() || member(requests.getRequestById(id).getBuyerHouseholdId());
    }

    public boolean reservation(String id) {
        if (admin()) return true;
        var r = reservations.getById(id);
        return member(r.getBuyerHouseholdId()) || member(r.getSellerHouseholdId());
    }

    public boolean buyer(String id) {
        if (admin()) return true;
        var r = reservations.getById(id);
        return member(r.getBuyerHouseholdId()) && subject() != null && subject().equals(r.getBuyerSubject());
    }
}
