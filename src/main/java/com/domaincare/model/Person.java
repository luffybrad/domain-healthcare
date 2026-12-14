package com.domaincare.model;

/** Common identity contract for patients, doctors and staff. */
public abstract class Person {
    public abstract int id();
    public abstract String name();
}
