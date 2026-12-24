package com.energyshare.transaction_service;

import com.energyshare.transaction_service.config.MarketplaceProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import com.energyshare.transaction_service.config.EventsProperties;

@EnableDiscoveryClient
@SpringBootApplication
@EnableConfigurationProperties({
		MarketplaceProperties.class,
		EventsProperties.class
})
public class TransactionServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(TransactionServiceApplication.class, args);
	}
}