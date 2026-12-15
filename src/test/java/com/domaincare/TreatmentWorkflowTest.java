package com.domaincare;

import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.model.Medicine;
import com.domaincare.model.Prescription.Item;
import com.domaincare.persistence.ObjectStore;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class TreatmentWorkflowTest {
    @TempDir Path directory;

    @Test
    void completionAndDispensingStayConsistentAcrossRestart() throws IOException {
        ObjectStore store = new ObjectStore(directory);
        ApplicationLogic app = new ApplicationLogic(store);
        char[] password = "DomainCareDemo".toCharArray();
        LocalDate date = LocalDate.now();
        app.login("reception", password);
        app.savePatient(null, "Demo Patient", date.minusYears(30), "", "");
        for (int index = 0; index < 4; index++) {
            var start = date.atTime(9 + index, 0);
            app.book(null, 1, index == 3 ? 2 : 1, 1, start, start.plusMinutes(30), BookingType.PHONE);
            app.changeStatus(3001 + index, Status.CONFIRMED);
            app.changeStatus(3001 + index, Status.CHECKED_IN);
        }

        app.login("doctor", password);
        assertThrows(IllegalArgumentException.class, () -> app.changeStatus(3004, Status.IN_CONSULTATION));
        assertThrows(IllegalArgumentException.class, () -> app.completeTreatment(3001, "Diagnosis", "Notes", List.of()));
        for (int id = 3001; id <= 3003; id++) app.changeStatus(id, Status.IN_CONSULTATION);
        Item medicineA = new Item(1, "Demo directions", 3);
        Item medicineB = new Item(2, "Demo directions", 4);
        assertThrows(IllegalArgumentException.class, () -> app.completeTreatment(3001, "Diagnosis", "Notes",
                List.of(new Item(1, "Demo directions", 0))));
        app.completeTreatment(3001, "Diagnosis", "Treatment notes", List.of(medicineA, medicineB, medicineA));
        app.completeTreatment(3002, "Diagnosis", "Observation only", List.of());
        app.completeTreatment(3003, "Diagnosis", "Treatment notes", List.of(
                medicineA, new Item(3, "Demo directions", 6), new Item(3, "Demo directions", 5)));
        assertEquals(Status.COMPLETED, app.schedule(date, false).get(0).appointment().status());
        assertNull(app.completedTreatment(3002).prescription());
        assertThrows(IllegalArgumentException.class, () -> app.dispense(3001));
        assertThrows(IllegalArgumentException.class, () -> app.completeTreatment(3001, "Again", "Notes", List.of()));

        app.login("pharmacy", password);
        assertEquals(2, app.prescriptions().size());
        assertThrows(IllegalArgumentException.class, () -> app.completedTreatment(3001));
        assertThrows(IllegalArgumentException.class, () -> app.dispense(3003));
        assertEquals(List.of(40, 25, 10), stock(app));
        assertNull(app.prescriptions().stream().filter(entry -> entry.appointmentId() == 3003)
                .findFirst().orElseThrow().prescription().dispensedAt());
        app.dispense(3001);
        assertEquals(List.of(34, 21, 10), stock(app));
        assertThrows(IllegalArgumentException.class, () -> app.dispense(3001));

        ApplicationLogic reopened = new ApplicationLogic(store);
        reopened.login("pharmacy", password);
        assertEquals(List.of(34, 21, 10), stock(reopened));
        assertNotNull(reopened.prescriptions().stream().filter(entry -> entry.appointmentId() == 3001)
                .findFirst().orElseThrow().prescription().dispensedAt());
        assertThrows(IllegalArgumentException.class, () -> reopened.dispense(3001));
    }

    private static List<Integer> stock(ApplicationLogic app) {
        return app.medicines().stream().map(Medicine::stock).toList();
    }
}
