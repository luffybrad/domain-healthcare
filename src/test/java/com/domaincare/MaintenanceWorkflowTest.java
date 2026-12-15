package com.domaincare;

import com.domaincare.ApplicationLogic.Role;
import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.model.Medicine;
import com.domaincare.model.Prescription.Item;
import com.domaincare.model.TreatmentRoom;
import com.domaincare.persistence.ObjectStore;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MaintenanceWorkflowTest {
    @TempDir Path directory;

    @Test
    void aPrescriptionCanBeIssuedAndDispensedBeforeTreatmentIsSaved() throws IOException {
        char[] password = "DomainCareDemo".toCharArray();
        var store = new ObjectStore(directory);
        var app = new ApplicationLogic(store);
        LocalDate date = LocalDate.now();
        app.login("reception", password);
        app.savePatient(null, "Demo patient", date.minusYears(25), "", "");
        app.book(null, 1, 1, 1, date.atTime(9, 0), date.atTime(9, 30), BookingType.PHONE);
        app.changeStatus(3001, Status.CONFIRMED);
        app.changeStatus(3001, Status.CHECKED_IN);
        app.login("doctor", password);
        app.changeStatus(3001, Status.IN_CONSULTATION);
        var items = List.of(new Item(1, "Demo directions", 2, "Demo dosage", "Demo duration"));
        app.issuePrescription(3001, items, "Demo instructions");
        assertThrows(IllegalArgumentException.class, () -> app.issuePrescription(3001, items, ""));
        assertThrows(IllegalArgumentException.class, () -> app.completedTreatment(3001));
        var reopened = new ApplicationLogic(store);
        reopened.login("pharmacy", password);
        reopened.dispense(3001);
        reopened.login("doctor", password);
        reopened.completeTreatment(3001, "Demo diagnosis", "Demo notes", List.of());
        assertNotNull(reopened.completedTreatment(3001).prescription().dispensedAt());
    }

    @Test
    void maintainedRecordsDriveBookingsPrescriptionsAndTheMedicineRegister() throws IOException {
        char[] password = "DomainCareDemo".toCharArray();
        var store = new ObjectStore(directory);
        var app = new ApplicationLogic(store);
        LocalDate date = LocalDate.now();
        app.login("admin", password);
        app.saveDoctor(null, "Dr. Demo", "Outpatients", "Respiratory medicine");
        int doctorId = app.doctors().get(3).id();
        app.saveStaff(null, "Dr. Demo", "demo.doctor", Role.DOCTOR, doctorId, password);
        app.saveRoom(null, "Demo room", TreatmentRoom.Status.MAINTENANCE, false);
        int roomId = app.rooms().get(2).id();
        app.saveMedicine(null, "Fictional medicine", 12, new BigDecimal("4.25"));
        int medicineId = app.medicines().get(3).id();
        app.saveDoctorSlot(null, doctorId, date, LocalTime.of(9, 0), LocalTime.of(10, 0), false);
        assertThrows(IllegalArgumentException.class, () -> app.saveDoctorSlot(null, doctorId, date,
                LocalTime.of(9, 30), LocalTime.of(10, 30), true));
        assertThrows(IllegalArgumentException.class, () -> app.deleteDoctor(doctorId));

        app.login("reception", password);
        app.savePatient(null, "Demo patient", date.minusYears(25), "", "", "P-042", "patient@example.test");
        assertEquals("P-042", app.patients("patient@example.test").get(0).patientNumber());
        assertThrows(IllegalArgumentException.class, () -> app.savePatient(null, "Duplicate",
                date.minusYears(25), "", "", "p-042", ""));
        assertThrows(IllegalArgumentException.class, () -> app.book(null, 1, doctorId, 1,
                date.atTime(9, 0), date.atTime(9, 30), BookingType.PHONE));
        assertThrows(IllegalArgumentException.class, () -> app.book(null, 1, doctorId, roomId,
                date.atTime(10, 0), date.atTime(10, 30), BookingType.WALK_IN));
        app.login("admin", password);
        app.saveRoom(roomId, "Demo room", TreatmentRoom.Status.ACTIVE, true);
        app.saveDoctorSlot(1, doctorId, date, LocalTime.of(7, 0), LocalTime.of(8, 0), true);
        app.login("reception", password);
        app.book(null, 1, doctorId, roomId, date.atTime(7, 0), date.atTime(7, 30),
                BookingType.PHONE, "Demo consultation");
        app.changeStatus(3001, Status.CONFIRMED);
        app.changeStatus(3001, Status.CHECKED_IN);
        assertEquals("Demo consultation", app.schedule(date, false).get(0).appointment().reason());
        assertThrows(IllegalArgumentException.class, () -> app.deletePatient(1));

        app.login("demo.doctor", password);
        app.changeStatus(3001, Status.IN_CONSULTATION);
        app.completeTreatment(3001, "Fictional diagnosis", "Demo treatment notes",
                List.of(new Item(medicineId, "Demo directions", 2, "Demo dosage", "Demo duration")),
                "Fictional prescription instructions");
        app.login("pharmacy", password);
        var prescription = app.prescriptions().get(0).prescription();
        assertNotNull(prescription.prescribedAt());
        assertEquals("Demo dosage", prescription.items().get(0).dosage());
        assertEquals("Demo duration", prescription.items().get(0).duration());
        assertEquals("Fictional prescription instructions", prescription.instructions());
        app.dispense(3001);
        assertThrows(IllegalArgumentException.class, () -> app.deleteMedicine(medicineId));

        var reopened = new ApplicationLogic(store);
        reopened.login("admin", password);
        Medicine row = reopened.medicines().stream().filter(item -> item.id() == medicineId).findFirst().orElseThrow();
        assertEquals(10, row.stock());
        assertEquals(new BigDecimal("4.25"), row.unitPrice());
        assertEquals("Respiratory medicine", reopened.doctors().get(3).specialty());
        assertEquals("Demo room", reopened.rooms().stream().filter(room -> room.id() == roomId).findFirst().orElseThrow().name());
        assertThrows(IllegalArgumentException.class, () -> reopened.deleteRoom(roomId));
        Path active = directory.resolve(Files.readString(directory.resolve("current-records")).trim());
        assertTrue(Files.isRegularFile(active.resolve("medicines.obj")));
        assertTrue(Files.isRegularFile(active.resolve("prescriptions.obj")));
        assertTrue(Files.isRegularFile(active.resolve("doctor-slots.obj")));
    }

    @Test
    void availabilityChangesCannotStrandActiveBookings() throws IOException {
        var store = new ObjectStore(directory);
        var app = new ApplicationLogic(store);
        var password = "DomainCareDemo".toCharArray();
        var date = LocalDate.now().plusDays(1);
        app.login("reception", password);
        app.savePatient(null, "Demo patient", date.minusYears(25), "", "");
        app.saveDoctorSlot(null, 1, date, LocalTime.of(7, 0), LocalTime.of(8, 0), true);
        app.book(null, 1, 1, 1, date.atTime(7, 0), date.atTime(7, 30), BookingType.PHONE);
        app.book(null, 1, 1, 1, date.atTime(10, 0), date.atTime(10, 30), BookingType.PHONE);
        assertThrows(IllegalArgumentException.class, () -> app.deleteDoctorSlot(1));
        assertThrows(IllegalArgumentException.class, () -> app.saveDoctorSlot(1, 1, date,
                LocalTime.of(7, 30), LocalTime.of(8, 0), true));
        assertThrows(IllegalArgumentException.class, () -> app.saveDoctorSlot(null, 1, date,
                LocalTime.of(9, 0), LocalTime.of(11, 0), false));
        app.login("admin", password);
        assertThrows(IllegalArgumentException.class,
                () -> app.saveRoom(1, "Room 101", TreatmentRoom.Status.MAINTENANCE, false));
        assertTrue(app.rooms().get(0).available());
        app.login("reception", password);
        assertEquals(2, app.schedule(date, false).size());
        assertEquals(LocalTime.of(7, 0), app.doctorSlots().get(0).start());
        app.changeStatus(3001, Status.CANCELLED);
        app.changeStatus(3002, Status.CANCELLED);
        app.deleteDoctorSlot(1);
        app.login("admin", password);
        app.saveRoom(1, "Room 101", TreatmentRoom.Status.MAINTENANCE, false);
        assertTrue(app.doctorSlots().isEmpty());
    }
}
