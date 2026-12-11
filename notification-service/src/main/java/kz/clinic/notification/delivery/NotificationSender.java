package kz.clinic.notification.delivery;

import kz.clinic.notification.domain.Notification;

/** Delivers a notification to the patient (e-mail, SMS, push ...). Throws if the delivery failed. */
public interface NotificationSender {

    void send(Notification notification);
}
