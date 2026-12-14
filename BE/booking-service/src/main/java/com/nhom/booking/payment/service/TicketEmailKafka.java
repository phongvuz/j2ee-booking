package com.nhom.booking.payment.service;

import com.nhom.booking.payment.entity.TicketEmail;
import com.nhom.booking.payment.repository.TicketEmailRepository;
import java.time.Clock;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@Slf4j
@ConditionalOnBooleanProperty(name = {"app.mail.enabled", "app.mail.kafka.enabled"})
public class TicketEmailKafka {
    private final TicketEmailRepository emails;
    private final TicketEmailSender sender;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public TicketEmailKafka(TicketEmailRepository emails, TicketEmailSender sender, KafkaTemplate<String, String> kafka,
            @Value("${app.mail.kafka.topic}") String topic, PlatformTransactionManager manager, Clock clock) {
        this.emails = emails;
        this.sender = sender;
        this.kafka = kafka;
        this.topic = topic;
        this.transaction = new TransactionTemplate(manager);
        this.clock = clock;
    }

    @Bean
    NewTopic ticketEmailTopic() {
        return TopicBuilder.name(topic).build();
    }

    @Scheduled(fixedDelayString = "${app.mail.poll-ms:30000}")
    public void publishDue() {
        var statuses = Set.of(TicketEmail.Status.PENDING, TicketEmail.Status.RETRY);
        for (long id : emails.findDueKafkaIds(statuses, clock.instant(), PageRequest.of(0, 20))) {
            try {
                transaction.executeWithoutResult(tx -> {
                    var email = emails.findForUpdate(id).orElse(null);
                    if (email == null || !email.readyForKafka(clock.instant())) return;
                    String orderId = Long.toString(id);
                    kafka.send(topic, orderId, orderId).join();
                    email.published(clock.instant());
                });
            } catch (RuntimeException failure) {
                log.warn("Không phát được sự kiện email vé cho đơn {}. Sẽ thử lại.", id, failure);
                break;
            }
        }
    }

    @KafkaListener(topics = "${app.mail.kafka.topic}", groupId = "${app.mail.kafka.group}")
    public void receive(String orderId) {
        sender.deliver(Long.parseLong(orderId));
    }
}
