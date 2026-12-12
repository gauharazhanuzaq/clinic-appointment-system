package kz.clinic.notification.delivery;

import kz.clinic.notification.domain.Notification;

public interface NotificationSender {

    void send(Notification notification);
}
