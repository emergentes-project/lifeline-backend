package com.upc.pe.lifeline.notifications.interfaces.rest.resources;

import java.util.UUID;

public record UnregisterNotificationTokenResource(String token, UUID consultationId) {
    public UnregisterNotificationTokenResource(String token) { this(token, null); }
}
