package com.energyshare.household_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@EnableDiscoveryClient

@SpringBootApplication
public class HouseholdServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(HouseholdServiceApplication.class, args);
	}

}
