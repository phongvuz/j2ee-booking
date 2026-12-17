package com.nhom.booking.payment.service;

import com.nhom.booking.payment.entity.TicketEmail;
import com.nhom.booking.payment.repository.TicketEmailRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

import java.time.Clock;
import java.util.Set;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
public class TicketEmailSender {

    private final TicketEmailRepository emails;
    private final JavaMailSender mailSender;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final String from;
    private final boolean kafkaEnabled;

    public TicketEmailSender(TicketEmailRepository emails, JavaMailSender mailSender,
                             PlatformTransactionManager transactionManager, Clock clock,
                             @Value("${app.mail.from}") String from,
                             @Value("${app.mail.kafka.enabled}") boolean kafkaEnabled) {
        Assert.hasText(from, "Cần cấu hình địa chỉ gửi email vé.");
        this.emails = emails;
        this.mailSender = mailSender;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.from = from;
        this.kafkaEnabled = kafkaEnabled;
    }

    @Scheduled(fixedDelayString = "${app.mail.poll-ms:30000}")
    public void sendDueEmails() {
        if (kafkaEnabled) return;
        var unsent = Set.of(TicketEmail.Status.PENDING, TicketEmail.Status.RETRY);
        for (Long id : emails.findDueIds(unsent, clock.instant(), PageRequest.of(0, 20))) {
            try {
                deliver(id);
            } catch (RuntimeException exception) {
                log.warn("Không cập nhật được email vé của đơn {}", id, exception);
            }
        }
    }

    public void deliver(long id) {
        transaction.executeWithoutResult(result -> sendOne(id));
    }

    private void sendOne(Long id) {
        TicketEmail email = emails.findForUpdate(id).orElse(null);
        if (email == null || email.getStatus() == TicketEmail.Status.SENT
                || email.getNextAttemptAt().isAfter(clock.instant())) return;

        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email.getRecipient());
        message.setSubject("Xác nhận vé " + email.getPnr());
        message.setText(email.body());

        // ponytail: SMTP có thể nhận thư trước khi tiến trình ghi SENT. Dùng nhà cung cấp có khóa chống gửi lặp nếu cần.
        try {
            mailSender.send(message);
            email.sent();
        } catch (MailException exception) {
            email.retry(clock.instant());
            log.warn("SMTP lỗi với đơn {}. Sẽ thử lại.", id);
        }
    }
}
