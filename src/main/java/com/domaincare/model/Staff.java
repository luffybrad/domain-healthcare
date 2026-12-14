package com.domaincare.model;

import com.domaincare.ApplicationLogic.Role;
import java.io.Serializable;

/** Staff details exposed to the administration screen. */
public final class Staff extends Person implements Serializable {
    private static final long serialVersionUID = 0L;
    private final int id;
    private final String name;
    private final String username;
    private final Role role;
    private final Integer doctorId;

    public Staff(int id, String name, String username, Role role, Integer doctorId) {
        this.id = id;
        this.name = name;
        this.username = username;
        this.role = role;
        this.doctorId = doctorId;
    }

    @Override public int id() { return id; }
    @Override public String name() { return name; }
    public String username() { return username; }
    public Role role() { return role; }
    public Integer doctorId() { return doctorId; }
}
