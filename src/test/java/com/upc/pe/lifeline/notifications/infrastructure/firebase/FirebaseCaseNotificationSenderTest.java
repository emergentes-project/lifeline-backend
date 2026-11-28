package com.upc.pe.lifeline.notifications.infrastructure.firebase;

import com.upc.pe.lifeline.notifications.domain.model.CasePushMessage;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

class FirebaseCaseNotificationSenderTest {
    @Test void disabledOrUnconfiguredProvidersNeverReportDelivery() {
        var message = new CasePushMessage("Case updated", "Open the app", UUID.randomUUID(), "ASSIGNED");
        for (var sender : List.of(new FirebaseCaseNotificationSender(false, ""),
                                  new FirebaseCaseNotificationSender(true, ""))) {
            assertThat(sender.isDisabled()).isTrue();
            assertThat(sender.send(message, List.of("device-token")).delivered()).isFalse();
        }
    }
}
