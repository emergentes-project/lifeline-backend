package com.upc.pe.lifeline.notifications.domain.services;

import com.upc.pe.lifeline.notifications.domain.model.CasePushMessage;
import com.upc.pe.lifeline.notifications.domain.model.NotificationSendResult;

import java.util.List;

public interface CaseNotificationSender {
    /** Disabled providers leave deliveries pending without consuming retry attempts. */
    default boolean isDisabled() { return false; }

    NotificationSendResult send(CasePushMessage message, List<String> tokens);
}
