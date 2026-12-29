package tn.esprit.energyshare.marketplace.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

@Component
@RequiredArgsConstructor
@Slf4j
public class TransactionEventListener {

    private final EnergyReservationService reservationService;

    @RabbitListener(queues = "${app.events.queue}")
    public void handleTransactionEvent(TransactionEvent event) {

        if (event == null || event.reservationId() == null) {
            log.error("Invalid transaction event received");
            return;
        }

        try {
            switch (event.eventType()) {

                case "TransactionConfirmed" ->
                        reservationService.confirmReservation(event.reservationId());

                case "TransactionCancelled" ->
                        reservationService.cancelFromTransaction(event.reservationId());

                default ->
                        log.warn("Unknown transaction event: {}", event.eventType());
            }

        } catch (Exception e) {
            log.error("Failed to process transaction event for reservation {}",
                    event.reservationId(), e);
            throw e;
        }
    }
}