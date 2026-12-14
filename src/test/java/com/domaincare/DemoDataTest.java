package com.domaincare;

import com.domaincare.model.Appointment.Status;
import com.domaincare.persistence.ObjectStore;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DemoDataTest {
    @TempDir Path directory;

    @Test
    void seedsAllRoleWorkflowsOnceAndKeepsUserEdits() throws Exception {
        var store = new ObjectStore(directory);
        var app = new ApplicationLogic(store);
        LocalDate day = LocalDate.now();
        char[] password = "DomainCareDemo".toCharArray();
        assertTrue(app.seedDemoData(day));
        assertFalse(app.seedDemoData(day));

        app.login("reception", password);
        assertEquals(6, app.patients("").size());
        assertEquals(4, app.schedule(day, true).size());
        assertEquals(new BigDecimal("250.00"), app.invoices().get(0).balance());
        assertEquals("Paid", app.invoices().get(1).status());
        assertEquals("Unpaid", app.invoices().get(2).status());
        app.recordPayment(1001, new BigDecimal("250.00"));
        app.login("doctor", password);
        assertEquals(Status.CHECKED_IN, app.schedule(day, false).get(0).appointment().status());
        app.login("pharmacy", password);
        assertEquals(2, app.prescriptions().size());
        app.dispense(3005);
        assertEquals(38, app.medicines().get(0).stock());
        app.login("admin", password);
        assertEquals(2, app.appointmentReport(day.minusDays(2), day, true).size());
        assertEquals(new BigDecimal("1750.00"), app.revenueReport(day, day).get(0).received());

        var reopened = new ApplicationLogic(store);
        assertFalse(reopened.seedDemoData(day.plusDays(1)));
        reopened.login("reception", password);
        assertEquals(6, reopened.patients("").size());
        assertEquals("Paid", reopened.invoices().get(0).status());
        reopened.login("pharmacy", password);
        assertEquals(38, reopened.medicines().get(0).stock());
    }

    @Test
    void skipsAnExistingUnseededStore() throws Exception {
        var store = new ObjectStore(directory);
        var app = new ApplicationLogic(store);
        app.login("reception", "DomainCareDemo".toCharArray());
        app.savePatient(null, "Existing record", LocalDate.of(1990, 1, 1), "", "");
        var reopened = new ApplicationLogic(store);
        assertFalse(reopened.seedDemoData(LocalDate.now()));
        reopened.login("reception", "DomainCareDemo".toCharArray());
        assertEquals(1, reopened.patients("").size());
        assertEquals("Existing record", reopened.patients("").get(0).name());
    }
}
