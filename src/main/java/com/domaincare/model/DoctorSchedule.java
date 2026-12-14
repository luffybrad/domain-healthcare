package com.domaincare.model;

import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;

public record DoctorSchedule(int doctorId, DayOfWeek day, LocalTime opens, LocalTime closes)
        implements Serializable {
    public boolean covers(LocalDateTime start, LocalDateTime end) {
        return start.toLocalDate().equals(end.toLocalDate()) && start.getDayOfWeek() == day
                && !start.toLocalTime().isBefore(opens) && !end.toLocalTime().isAfter(closes);
    }
}
