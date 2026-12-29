package tn.esprit.energyshare.gateway.controller;

import java.time.Duration;
import java.util.List;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
public class ReadinessController {
    private static final List<String> SERVICES = List.of(
            "http://user-household-service/actuator/health",
            "http://energy-monitoring-service/actuator/health",
            "http://energy-marketplace-service/actuator/health",
            "http://transaction-service/actuator/health",
            "http://rag-assistant-service/health");

    private final WebClient client;

    public ReadinessController(ReactorLoadBalancerExchangeFilterFunction loadBalancer) {
        client = WebClient.builder().filter(loadBalancer).build();
    }

    // Eureka may already report UP while this gateway's load balancer still has no instances.
    // Keep liveness independent and never expose individual service details.
    @GetMapping("/ready")
    public Mono<ResponseEntity<Void>> ready() {
        return Flux.fromIterable(SERVICES)
                .flatMap(uri -> client.get().uri(uri).exchangeToMono(response ->
                        Mono.just(response.statusCode().is2xxSuccessful()))
                        .timeout(Duration.ofSeconds(4))
                        .onErrorReturn(false))
                .all(Boolean.TRUE::equals)
                .map(up -> ResponseEntity.status(up ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).build());
    }
}
