package com.domaincare.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** An issued invoice retains its original addressee and charge amounts. */
public record Invoice(int id, int appointmentId, Integer noShowAppointmentId,
        String patientName, String mailingAddress, LocalDateTime issuedAt,
        BigDecimal medicalFee, BigDecimal penalty, List<Payment> payments) implements Serializable {
    public Invoice {
        payments = List.copyOf(payments);
    }

    public record Payment(LocalDateTime receivedAt, BigDecimal amount) implements Serializable {}

    public String number() {
        return "INV" + id;
    }

    public BigDecimal total() {
        return medicalFee.add(penalty);
    }

    public BigDecimal paid() {
        return payments.stream().map(Payment::amount)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    public BigDecimal balance() {
        return total().subtract(paid());
    }

    public String status() {
        if (balance().signum() == 0) return "Paid";
        return paid().signum() == 0 ? "Unpaid" : "Partially paid";
    }
}
