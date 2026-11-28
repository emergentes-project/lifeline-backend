package com.upc.pe.lifeline.notifications.interfaces.rest.controllers;

import com.upc.pe.lifeline.notifications.domain.services.NotificationTokenCommandService;
import com.upc.pe.lifeline.notifications.interfaces.rest.resources.RegisterNotificationTokenResource;
import com.upc.pe.lifeline.notifications.interfaces.rest.resources.UnregisterNotificationTokenResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestHeader;
import com.upc.pe.lifeline.casemanagement.application.internal.security.GuestConsultationAccess;

import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping(value = "/api/v1/notification-tokens", consumes = APPLICATION_JSON_VALUE)
public class NotificationTokenController {
    private final NotificationTokenCommandService notificationTokens;
    private final GuestConsultationAccess guestAccess;

    public NotificationTokenController(NotificationTokenCommandService notificationTokens,
                                       GuestConsultationAccess guestAccess) {
        this.notificationTokens = notificationTokens;
        this.guestAccess = guestAccess;
    }

    @PostMapping
    public ResponseEntity<Void> register(@RequestBody RegisterNotificationTokenResource resource,
            @RequestHeader(value = "X-Consultation-Token", required = false) String guestToken,
                                         Authentication authentication) {
        UUID citizen = citizenUserId(authentication);
        if (citizen == null) {
            if (resource.consultationId() == null) throw new IllegalArgumentException("Consultation is required");
            guestAccess.require(resource.consultationId(), guestToken);
        }
        notificationTokens.register(resource.token(), resource.consultationId(), citizen);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> unregister(@RequestBody UnregisterNotificationTokenResource resource,
            @RequestHeader(value = "X-Consultation-Token", required = false) String guestToken,
                                           Authentication authentication) {
        UUID citizen = citizenUserId(authentication);
        if (citizen != null) {
            notificationTokens.unregister(resource.token(), citizen);
        } else {
            if (resource.consultationId() == null) throw new org.springframework.security.authentication.InsufficientAuthenticationException("Consultation access is required");
            guestAccess.require(resource.consultationId(), guestToken);
            notificationTokens.unregisterGuest(resource.token(), resource.consultationId());
        }
        return ResponseEntity.noContent().build();
    }

    private UUID citizenUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        boolean citizen = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_CITIZEN".equals(authority.getAuthority()));
        if (!citizen) {
            throw new AccessDeniedException("You do not have permission to access this resource");
        }
        return UUID.fromString(authentication.getName());
    }

    private UUID requireCitizen(Authentication authentication) {
        UUID citizenUserId = citizenUserId(authentication);
        if (citizenUserId == null) {
            throw new AccessDeniedException("You do not have permission to access this resource");
        }
        return citizenUserId;
    }
}
