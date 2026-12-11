package kz.clinic.notification.delivery;

import kz.clinic.notification.domain.Notification;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "clinic.notification", name = "sender", havingValue = "failing")
public class FailingNotificationSender implements NotificationSender {

    @Override
    public void send(Notification notification) {
        throw new IllegalStateException("Simulated delivery failure (clinic.notification.sender=failing)");
    }
}
