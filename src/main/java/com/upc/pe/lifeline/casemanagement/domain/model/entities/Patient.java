package com.upc.pe.lifeline.casemanagement.domain.model.entities;

import com.upc.pe.lifeline.casemanagement.domain.model.aggregates.ConsultationSubmission;
import com.upc.pe.lifeline.shared.domain.model.entities.AuditableModel;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Entity
public class Patient extends AuditableModel {

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consultation_id", nullable = false, unique = true)
    private ConsultationSubmission consultationSubmission;

    @Column(length = 150)
    private String name;

    private Integer ageYears;

    @Column(columnDefinition = "text")
    private String locationDescription;

    @Column(length = 120)
    private String province;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(length = 30)
    private String phone;

    @Column(columnDefinition = "text")
    private String allergies;

    @Column(length = 3)
    private String bloodType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<Map<String, Object>> familyContacts = new ArrayList<>();

    public Patient() {}

    public Patient(ConsultationSubmission consultationSubmission, String name,
                   Integer ageYears, String locationDescription, String province,
                   BigDecimal latitude, BigDecimal longitude, String phone) {
        this(consultationSubmission, name, ageYears, locationDescription, province,
                latitude, longitude, phone, null, null, List.of());
    }

    public Patient(ConsultationSubmission consultationSubmission, String name,
                   Integer ageYears, String locationDescription, String province,
                   BigDecimal latitude, BigDecimal longitude, String phone,
                   String allergies, String bloodType,
                   List<Map<String, Object>> familyContacts) {
        this.consultationSubmission = consultationSubmission;
        this.name = name;
        this.ageYears = ageYears;
        this.locationDescription = locationDescription;
        this.province = province;
        this.latitude = latitude;
        this.longitude = longitude;
        this.phone = normalizePhone(phone);
        this.allergies = allergies == null || allergies.isBlank() ? null : allergies.strip();
        this.bloodType = normalizeBloodType(bloodType);
        this.familyContacts = familyContacts == null
                ? new ArrayList<>() : new ArrayList<>(familyContacts);
    }

    private static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String trimmed = phone.strip();
        if (trimmed.length() > 30) {
            throw new IllegalArgumentException("Patient phone must not exceed 30 characters");
        }
        return trimmed;
    }

    private static String normalizeBloodType(String bloodType) {
        if (bloodType == null || bloodType.isBlank()) {
            return null;
        }
        String value = bloodType.strip().toUpperCase();
        if (!value.matches("A[+-]|B[+-]|AB[+-]|O[+-]")) {
            throw new IllegalArgumentException("Patient blood type is invalid");
        }
        return value;
    }
}
