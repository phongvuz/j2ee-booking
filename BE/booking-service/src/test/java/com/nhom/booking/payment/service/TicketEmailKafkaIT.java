package com.nhom.booking.payment.service;

import java.nio.file.Path;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Run explicitly after packaging the four service JARs. */
class TicketEmailKafkaIT {
    @Test
    void paidTicketIsDeliveredThroughKafkaAfterSmtpRecovers() throws Exception {
        var broker = new EmbeddedKafkaKraftBroker(1, 1);
        try {
            broker.afterPropertiesSet();
            Path log = Path.of("target", "ticket-email-kafka-it.log").toAbsolutePath();
            var runner = new ProcessBuilder("node", "BE/tests/integration.cjs", "--no-build", "--kafka")
                    .directory(Path.of("../..").toRealPath().toFile())
                    .redirectErrorStream(true).redirectOutput(log.toFile());
            runner.environment().put("KAFKA_BOOTSTRAP_SERVERS", broker.getBrokersAsString());
            assertEquals(0, runner.start().waitFor(), Files.readString(log));
        } finally {
            broker.destroy();
        }
    }
}
