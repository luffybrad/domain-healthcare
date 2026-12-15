package com.domaincare;

import com.domaincare.ApplicationLogic.Role;
import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.persistence.ObjectStore;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AdministratorWorkflowTest {
    @TempDir Path directory;
    private static final String DEMO_PASSWORD = "DomainCareDemo";

    @Test
    void managedStaffCredentialsAndPermissionsSurviveRestart() throws IOException {
        ObjectStore store = new ObjectStore(directory);
        ApplicationLogic app = new ApplicationLogic(store);
        app.login("reception", DEMO_PASSWORD.toCharArray());
        assertThrows(IllegalArgumentException.class, app::staff);
        assertThrows(IllegalArgumentException.class, () -> app.saveStaff(
                null, "Unauthorized", "unauthorized", Role.ADMINISTRATOR, null, DEMO_PASSWORD.toCharArray()));

        app.login("admin", DEMO_PASSWORD.toCharArray());
        assertEquals(4, app.staff().size());
        char[] initial = "FirstPassword".toCharArray();
        assertThrows(IllegalArgumentException.class,
                () -> app.saveStaff(null, "Duplicate", " ADMIN ", Role.RECEPTIONIST, null, initial));
        assertThrows(IllegalArgumentException.class,
                () -> app.saveStaff(1001, "Admin", "admin", Role.RECEPTIONIST, null, new char[0]));
        assertThrows(IllegalArgumentException.class,
                () -> app.saveStaff(null, "Other doctor", "other-doctor", Role.DOCTOR, 1, initial));
        app.saveStaff(null, "Staff member", "staff.member", Role.RECEPTIONIST, null, initial);
        int id = app.staff().get(4).id();
        app.saveStaff(id, "Staff member updated", "staff.member", Role.PHARMACIST, null, new char[0]);
        assertEquals(Role.PHARMACIST, app.login("staff.member", initial));

        app.login("admin", DEMO_PASSWORD.toCharArray());
        char[] replacement = "NewPassword".toCharArray();
        app.saveStaff(id, "Dr. Morgan", "morgan", Role.DOCTOR, 2, replacement);
        ApplicationLogic reopened = new ApplicationLogic(store);
        assertThrows(IllegalArgumentException.class, () -> reopened.login("staff.member", initial));
        assertThrows(IllegalArgumentException.class, () -> reopened.login("morgan", initial));
        assertEquals(Role.DOCTOR, reopened.login("MORGAN", replacement));
        assertThrows(IllegalArgumentException.class, reopened::staff);
        reopened.login("admin", DEMO_PASSWORD.toCharArray());
        assertEquals(Integer.valueOf(2), reopened.staff().get(4).doctorId());
    }

    @Test
    void reportsFilterByDateAndSeparateInvoiceChargesFromActualReceipts() throws IOException {
        ApplicationLogic app = new ApplicationLogic(new ObjectStore(directory));
        LocalDate billingDate = LocalDate.now();
        LocalDate appointmentDate = billingDate.minusDays(1);
        app.login("reception", DEMO_PASSWORD.toCharArray());
        app.savePatient(null, "Demo Patient", appointmentDate.minusYears(30), "", "");
        app.book(null, 1, 1, 1, appointmentDate.atTime(9, 0), appointmentDate.atTime(9, 30), BookingType.PHONE);
        app.book(null, 1, 1, 1, appointmentDate.atTime(10, 0), appointmentDate.atTime(10, 30), BookingType.PHONE);
        app.book(null, 1, 1, 1, billingDate.atTime(9, 0), billingDate.atTime(9, 30), BookingType.PHONE);
        app.changeStatus(3001, Status.CONFIRMED);
        app.changeStatus(3001, Status.NO_SHOW);
        app.changeStatus(3002, Status.CANCELLED);
        app.issueInvoice(3001, null, BigDecimal.ZERO, new BigDecimal("50"));
        app.recordPayment(1001, new BigDecimal("12.50"));
        assertThrows(IllegalArgumentException.class, () -> app.revenueReport(billingDate, billingDate));
        assertThrows(IllegalArgumentException.class,
                () -> app.appointmentReport(appointmentDate, appointmentDate, false));

        app.login("admin", DEMO_PASSWORD.toCharArray());
        assertEquals(List.of(3001, 3002), app.appointmentReport(appointmentDate, appointmentDate, false)
                .stream().map(ApplicationLogic.AppointmentReportRow::id).toList());
        assertEquals(List.of(3001), app.appointmentReport(appointmentDate, billingDate, true)
                .stream().map(ApplicationLogic.AppointmentReportRow::id).toList());
        assertTrue(app.revenueReport(appointmentDate, appointmentDate).isEmpty());
        assertEquals(List.of(new ApplicationLogic.RevenueRow(billingDate,
                new BigDecimal("50.00"), new BigDecimal("12.50"))), app.revenueReport(billingDate, billingDate));
        assertThrows(IllegalArgumentException.class, () -> app.revenueReport(billingDate, appointmentDate));
    }
}
