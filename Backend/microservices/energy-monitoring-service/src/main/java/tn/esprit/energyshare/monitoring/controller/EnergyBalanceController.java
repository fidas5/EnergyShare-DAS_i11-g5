package tn.esprit.energyshare.monitoring.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.energyshare.monitoring.dto.EnergyBalanceRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.service.EnergyBalanceService;


import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/energy")
public class EnergyBalanceController {

    private final EnergyBalanceService service;

    public EnergyBalanceController(EnergyBalanceService service){
        this.service = service;
    }

    @PostMapping("/balances")
    public ResponseEntity<EnergyBalance> create(
            @Valid @RequestBody EnergyBalanceRequest request) {
        EnergyBalance balance = service.createBalance(request);
        return ResponseEntity.created(URI.create(
                "/api/energy/balances/" + balance.getId())).body(balance);
    }

    @GetMapping("/balances/{id}")
    public EnergyBalance get(@PathVariable Long id) {
        return service.getBalance(id);
    }

    @PutMapping("/balances/{id}")
    public EnergyBalance update(@PathVariable Long id,
                                @Valid @RequestBody EnergyBalanceRequest request) {
        return service.updateBalance(id, request);
    }

    @DeleteMapping("/balances/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteBalance(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/households/{householdId}/balances")
    public List<EnergyBalance> list(@PathVariable String householdId) {
        return service.listBalances(householdId);
    }

    public record DeclaredSurplus(String householdId, LocalDate periodStart, LocalDate periodEnd,
                                  double surplusKwh, String basis) {}

    @GetMapping("/households/{householdId}/surplus")
    public DeclaredSurplus surplus(@PathVariable String householdId,
                                   @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return new DeclaredSurplus(householdId.trim(), from, to,
                service.declaredSurplus(householdId, from, to), "MANUAL_DECLARATION");
    }

    @GetMapping("/households/{householdId}/balance")
    public EnergyBalance getForPeriod(
            @PathVariable String householdId,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to) {
        return service.getBalanceForPeriod(householdId, from, to);
    }
}
