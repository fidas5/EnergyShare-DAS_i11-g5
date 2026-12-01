package tn.esprit.energyshare.marketplace.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class InstanceController {

    @Value("${server.port}")
    private String port;

    @GetMapping("/api/offers/instance")
    public Map<String, String> instance() {
        return Map.of(
                "message", "Marketplace accessible via API Gateway",
                "service", "energy-marketplace-service",
                "instance", port
        );
    }
}