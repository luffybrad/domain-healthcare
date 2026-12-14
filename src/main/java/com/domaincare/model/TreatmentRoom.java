package com.domaincare.model;

import java.io.Serializable;

public record TreatmentRoom(int id, String name, Status status, boolean unavailable) implements Serializable {
    public enum Status { ACTIVE, MAINTENANCE, CLOSED }

    public TreatmentRoom {
        if (status == null) status = Status.ACTIVE;
    }

    public boolean available() {
        return status == Status.ACTIVE && !unavailable;
    }

    @Override
    public String toString() {
        return name;
    }
}
