package com.energyshare.household_service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InstanceInfoController {

    @Value("${server.port}")
    private String port;

    @GetMapping("/api/users/instance-info")
    public String instanceInfo() {
        return "Réponse de l'instance user-household sur le port " + port;
    }
}
