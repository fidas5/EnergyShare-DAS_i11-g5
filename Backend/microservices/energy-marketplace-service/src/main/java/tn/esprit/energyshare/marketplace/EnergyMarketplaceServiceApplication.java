package tn.esprit.energyshare.marketplace;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@EnableMongoAuditing
@EnableDiscoveryClient
@SpringBootApplication
@EnableFeignClients(basePackages = "tn.esprit.energyshare.marketplace.client")
public class EnergyMarketplaceServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(EnergyMarketplaceServiceApplication.class, args);
	}

}
