package com.domaincare.model;

import java.io.Serializable;
import java.time.LocalDate;

public final class Patient extends Person implements Serializable {
    private static final long serialVersionUID = 0L;
    private final int id;
    private final String name;
    private final LocalDate birthDate;
    private final String phone;
    private final String address;
    private final String patientNumber;
    private final String email;

    public Patient(int id, String name, LocalDate birthDate, String phone, String address,
            String patientNumber, String email) {
        this.id = id;
        this.name = name;
        this.birthDate = birthDate;
        this.phone = phone;
        this.address = address;
        this.patientNumber = patientNumber;
        this.email = email;
    }

    @Override public int id() { return id; }
    @Override public String name() { return name; }
    public LocalDate birthDate() { return birthDate; }
    public String phone() { return phone; }
    public String address() { return address; }
    public String patientNumber() { return patientNumber == null ? "PAT" + id : patientNumber; }
    public String email() { return email == null ? "" : email; }

    @Override
    public String toString() {
        return name + " (#" + id + ")";
    }
}
