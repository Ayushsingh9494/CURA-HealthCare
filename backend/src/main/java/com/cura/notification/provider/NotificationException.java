package com.cura.notification.provider;

/** A notification could not be delivered. The message is stored on the delivery row, so it must not contain PHI. */
public class NotificationException extends RuntimeException {

    public NotificationException(String message) {
        super(message);
    }

    public NotificationException(String message, Throwable cause) {
        super(message, cause);
    }
}
