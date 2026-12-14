package com.domaincare.model;

import java.io.Serializable;
import java.time.LocalDateTime;

public record Appointment(int id, int patientId, int doctorId, int roomId,
        LocalDateTime start, LocalDateTime end, BookingType type, Status status, String reason)
        implements Serializable {
    public Appointment {
        if (reason == null) reason = "";
    }
    public enum BookingType { PHONE, WALK_IN }
    public enum Status {
        BOOKED, CONFIRMED, CHECKED_IN, IN_CONSULTATION, COMPLETED, CANCELLED, NO_SHOW
    }
}
