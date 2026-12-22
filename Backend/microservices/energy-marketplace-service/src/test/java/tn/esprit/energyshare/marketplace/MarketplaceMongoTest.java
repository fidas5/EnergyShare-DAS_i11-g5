package tn.esprit.energyshare.marketplace;

import tn.esprit.energyshare.marketplace.service.HouseholdVerificationService;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import tn.esprit.energyshare.marketplace.config.MongoTransactionConfig;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyOfferRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyRequestRepository;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;
import tn.esprit.energyshare.marketplace.service.MonitoringVerificationService;
import tn.esprit.energyshare.marketplace.dto.SurplusResponseDTO;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;


// Explicitly target a disposable local replica set. Never use the application's MongoDB URI.
abstract class MarketplaceMongoTest {
    @Configuration
    @EnableTransactionManagement
    static class Transactions {}


    private final String database = "marketplace_test_" + UUID.randomUUID().toString().replace("-", "");
    protected volatile double surplusKwh = 5.0;
    protected final LocalDateTime past = LocalDateTime.now().minusHours(1);
    protected final LocalDateTime future = LocalDateTime.now().plusHours(1);

    protected AnnotationConfigApplicationContext instance(Class<?>... extra) {
        var context = new AnnotationConfigApplicationContext();
        String uri = "mongodb://127.0.0.1:" + System.getenv("EXPIRATION_TEST_PORT")
                + "/?directConnection=true&serverSelectionTimeoutMS=5000";
        context.registerBean(MongoClient.class, () -> MongoClients.create(uri));
        context.registerBean(SimpleMongoClientDatabaseFactory.class, () ->
                new SimpleMongoClientDatabaseFactory(context.getBean(MongoClient.class), database));
        context.registerBean(MongoTemplate.class, () ->
                new MongoTemplate(context.getBean(SimpleMongoClientDatabaseFactory.class)));
        context.registerBean(EnergyReservationRepository.class, () ->
                new MongoRepositoryFactory(context.getBean(MongoTemplate.class))
                        .getRepository(EnergyReservationRepository.class));
        context.registerBean(EnergyOfferRepository.class, () ->
                new MongoRepositoryFactory(context.getBean(MongoTemplate.class))
                        .getRepository(EnergyOfferRepository.class));
        context.registerBean(EnergyRequestRepository.class, () ->
                new MongoRepositoryFactory(context.getBean(MongoTemplate.class))
                        .getRepository(EnergyRequestRepository.class));
        context.registerBean(HouseholdVerificationService.class, () -> org.mockito.Mockito.mock(HouseholdVerificationService.class));
        context.registerBean(MonitoringVerificationService.class, () ->
                new MonitoringVerificationService((seller, start, end) ->
                        new SurplusResponseDTO(seller, surplusKwh, start, end)));
        context.register(Transactions.class, MongoTransactionConfig.class,
                EnergyOfferService.class, EnergyReservationService.class);
        if (extra.length > 0) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                    "expirationTest", Map.of("marketplace.expiration.delay-ms", "150",
                            "marketplace.expiration.enabled", "true")));
            context.register(extra);
        }
        context.refresh();
        return context;
    }

}
