package com.domaincare.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/** A dated availability entry that overrides the regular working hours. */
public record DoctorSlot(int id, int doctorId, LocalDate date, LocalTime start,
        LocalTime end, boolean available) implements Serializable {}
