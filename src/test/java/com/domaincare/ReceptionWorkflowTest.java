package com.domaincare;

import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.persistence.ObjectStore;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ReceptionWorkflowTest {
    @TempDir Path directory;

    @Test
    void bookingRulesAndScheduleSurviveRestart() throws IOException {
        ObjectStore store = new ObjectStore(directory);
        ApplicationLogic logic = new ApplicationLogic(store);
        char[] password = "DomainCareDemo".toCharArray();
        assertThrows(IllegalArgumentException.class, () -> logic.login("reception", new char[0]));
        logic.login("reception", password);
        LocalDate date = LocalDate.now().plusDays(1);
        logic.savePatient(null, "Demo Patient", LocalDate.of(1988, 1, 1), "", "");
        logic.savePatient(null, "Second Patient", LocalDate.of(1989, 1, 1), "", "");
        logic.book(null, 1, 1, 1, date.atTime(9, 0), date.atTime(9, 30), BookingType.PHONE);
        assertEquals(java.util.List.of(Status.CONFIRMED, Status.CANCELLED),
                logic.availableStatusChanges(3001));
        logic.changeStatus(3001, Status.CONFIRMED);
        assertThrows(IllegalArgumentException.class, () -> logic.changeStatus(3001, Status.CHECKED_IN));
        assertThrows(IllegalArgumentException.class, () -> logic.changeStatus(3001, Status.NO_SHOW));
        assertThrows(IllegalArgumentException.class, () -> logic.book(null, 2, 1, 2,
                date.atTime(9, 15), date.atTime(9, 45), BookingType.PHONE));
        assertThrows(IllegalArgumentException.class, () -> logic.book(null, 2, 2, 1,
                date.atTime(9, 15), date.atTime(9, 45), BookingType.PHONE));
        assertThrows(IllegalArgumentException.class, () -> logic.book(null, 2, 1, 2,
                date.atTime(6, 0), date.atTime(6, 30), BookingType.PHONE));
        logic.book(null, 2, 1, 1, date.atTime(9, 30), date.atTime(10, 0), BookingType.PHONE);
        logic.changeStatus(3001, Status.CANCELLED);
        assertTrue(logic.availableStatusChanges(3001).isEmpty());
        logic.book(null, 1, 2, 1, date.atTime(9, 0), date.atTime(9, 30), BookingType.WALK_IN);
        assertEquals(java.util.List.of(1, 3), logic.availableDoctors(null, 2, 2,
                date.atTime(9, 0), date.atTime(9, 30)).stream()
                .map(ApplicationLogic.Doctor::id).toList());
        logic.book(3002, 2, 1, 1, date.atTime(10, 0), date.atTime(10, 30), BookingType.PHONE);

        ApplicationLogic reopened = new ApplicationLogic(store);
        reopened.login("reception", password);
        assertEquals(3, reopened.schedule(date, true).size());
        assertEquals(2, reopened.schedule(date, false).size());
        assertEquals("Room 101", reopened.schedule(date, false).get(0).room().name());
        assertEquals(date.atTime(10, 0), reopened.schedule(date, false).get(1).appointment().start());
        reopened.login("doctor", password);
        assertEquals(1, reopened.schedule(date, false).size());
        assertThrows(IllegalArgumentException.class, () -> reopened.patients(""));
    }

    @Test
    void phoneBookingsRequireConfirmationWhileWalkInsCanCheckInDirectly() throws IOException {
        var app = new ApplicationLogic(new ObjectStore(directory));
        var day = LocalDate.now();
        app.login("reception", "DomainCareDemo".toCharArray());
        app.savePatient(null, "Demo patient", day.minusYears(30), "", "");
        app.book(null, 1, 1, 1, day.atTime(9, 0), day.atTime(9, 30), BookingType.PHONE);
        assertThrows(IllegalArgumentException.class, () -> app.changeStatus(3001, Status.CHECKED_IN));
        app.changeStatus(3001, Status.CONFIRMED);
        app.changeStatus(3001, Status.CHECKED_IN);
        app.book(null, 1, 1, 1, day.atTime(10, 0), day.atTime(10, 30), BookingType.WALK_IN);
        app.changeStatus(3002, Status.CHECKED_IN);
        assertEquals(Status.CHECKED_IN, app.schedule(day, false).get(1).appointment().status());
    }
}
