package tn.esprit.energyshare.marketplace.config;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;

@Configuration
public class MongoConnectionTest {
    private static final Logger log = LoggerFactory.getLogger(MongoConnectionTest.class);

    @Bean
    CommandLineRunner testConnection(MongoTemplate mongo) {
        return args -> {
            mongo.executeCommand(new Document("ping", 1));
            log.info("Connected to Marketplace database {}", mongo.getDb().getName());
        };
    }
}
