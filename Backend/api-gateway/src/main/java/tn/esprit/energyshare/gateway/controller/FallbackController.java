package tn.esprit.energyshare.gateway.controller;


import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;

@RestController
public class FallbackController {

    @GetMapping("/fallback/monitoring")
    public Mono<ResponseEntity<Map<String, Object>>> monitoringFallback() {

        return Mono.just(ResponseEntity.ok(Map.of(
                "message", "Service Energy Monitoring temporairement indisponible",
                "degraded", true
        )));
    }


    // The circuit breaker forwards the original HTTP method, including writes.
    @RequestMapping("/fallback/marketplace")
    public Mono<ResponseEntity<Map<String, Object>>> marketplaceFallback() {

        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "message", "Service Energy Marketplace temporairement indisponible",
                "degraded", true
        )));
    }
    @GetMapping("/fallback/transaction")
    public Mono<ResponseEntity<Map<String, Object>>> transactionFallback() {

        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "service", "Transaction Service",
                "message", "Le service Transaction est temporairement indisponible",
                "degraded", true
        )));
    }
    @RequestMapping("/fallback/user-household")
    public Mono<ResponseEntity<Map<String, String>>> userHouseholdFallback() {
        return Mono.just(ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "service", "user-household-service",
                        "message", "Le service User & Household est temporairement indisponible. Veuillez réessayer plus tard.")));
    }


    @RequestMapping("/fallback/rag")
    public Mono<ResponseEntity<Map<String, Object>>> ragFallback() {

        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "service", "RAG Assistant",
                "message", "RAG Assistant Service is temporarily unavailable",
                "degraded", true
        )));
    }




}
