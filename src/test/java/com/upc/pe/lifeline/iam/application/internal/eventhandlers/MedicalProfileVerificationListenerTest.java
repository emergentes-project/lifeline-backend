package com.upc.pe.lifeline.iam.application.internal.eventhandlers;

import com.upc.pe.lifeline.iam.domain.model.aggregates.MedicalProfile;
import com.upc.pe.lifeline.iam.domain.model.aggregates.User;
import com.upc.pe.lifeline.iam.domain.model.commands.RegisterMedicalProfessionalCommand;
import com.upc.pe.lifeline.iam.domain.services.UserCommandService;
import com.upc.pe.lifeline.iam.infrastructure.persistence.jpa.repositories.MedicalProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:medical_verification;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "authorization.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cloudinary.enabled=false"
})
@ActiveProfiles("medical-verification-test")
class MedicalProfileVerificationListenerTest {
    @Autowired
    private UserCommandService userCommandService;

    @Autowired
    private MedicalProfileRepository medicalProfileRepository;

    @Test
    void approvesAUniqueLicenseWithTheRequiredStructureAfterRegistration() {
        var user = register("012345");
        MedicalProfile profile = awaitStatus(user.getId(), "APPROVED");

        assertThat(profile.getProfessionalLicenseNumber()).isEqualTo("012345");
        assertThat(profile.getVerificationStatus()).isEqualTo("APPROVED");
        assertThat(profile.getVerifiedAt()).isNotNull();
    }

    @Test
    void rejectsDuplicateAndMalformedLicensesWithoutRejectingRegistration() {
        var first = register("CMP-123456");
        awaitStatus(first.getId(), "APPROVED");
        var duplicate = register("CMP-123456");
        var malformed = register("CMP");

        assertThat(awaitStatus(first.getId(), "APPROVED").getVerificationStatus()).isEqualTo("APPROVED");
        assertThat(awaitStatus(duplicate.getId(), "REJECTED").getVerificationStatus()).isEqualTo("REJECTED");
        assertThat(awaitStatus(malformed.getId(), "REJECTED").getVerificationStatus()).isEqualTo("REJECTED");
    }

    private User register(String licenseNumber) {
        return userCommandService.handle(new RegisterMedicalProfessionalCommand(
                UUID.randomUUID() + "@example.com", "ClaveSegura123!", "Luis", "Ruiz", null,
                "DOCTOR", licenseNumber, null));
    }

    private MedicalProfile awaitStatus(UUID userId, String expectedStatus) {
        long deadline = System.nanoTime() + 5_000_000_000L;
        MedicalProfile profile;
        do {
            profile = medicalProfileRepository.findByUser_Id(userId).orElseThrow();
            if (expectedStatus.equals(profile.getVerificationStatus())) {
                return profile;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for medical verification", exception);
            }
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Medical profile did not reach status " + expectedStatus);
    }
}
