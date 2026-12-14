package com.domaincare.model;

import java.io.Serializable;
import java.time.LocalDateTime;

public record Treatment(int appointmentId, String diagnosis, String notes,
        LocalDateTime completedAt, Prescription prescription) implements Serializable {}
