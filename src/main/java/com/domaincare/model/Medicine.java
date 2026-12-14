package com.domaincare.model;

import java.io.Serializable;
import java.math.BigDecimal;

/** Stock is measured in the same units as quantities on prescriptions. */
public record Medicine(int id, String name, int stock, BigDecimal unitPrice) implements Serializable {
    public Medicine {
        if (unitPrice == null) unitPrice = BigDecimal.ZERO.setScale(2);
    }
    @Override
    public String toString() {
        return name;
    }
}
