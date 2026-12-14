package com.domaincare.model;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/** A prescription is pending until the pharmacist records dispensing. */
public record Prescription(List<Item> items, LocalDateTime dispensedAt,
        LocalDateTime prescribedAt, String instructions) implements Serializable {
    public Prescription {
        items = List.copyOf(items);
        if (instructions == null) instructions = "";
    }

    public record Item(int medicineId, String instructions, int quantity,
            String dosage, String duration) implements Serializable {
        public Item {
            if (dosage == null) dosage = "";
            if (duration == null) duration = "";
        }

        public Item(int medicineId, String instructions, int quantity) {
            this(medicineId, instructions, quantity, "", "");
        }
    }
}
