package kz.clinic.notification.delivery;

import kz.clinic.notification.domain.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Default sender: "delivers" by writing the message to the log (no real e-mail/SMS provider in this project).
 * Active unless {@code clinic.notification.sender} says otherwise.
 */
@Component
@ConditionalOnProperty(prefix = "clinic.notification", name = "sender", havingValue = "log", matchIfMissing = true)
public class LogNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LogNotificationSender.class);

    @Override
    public void send(Notification n) {
        log.info("Notification {} to patient {}: {}", n.getType(), n.getPatientId(), n.getMessage());
    }
}
