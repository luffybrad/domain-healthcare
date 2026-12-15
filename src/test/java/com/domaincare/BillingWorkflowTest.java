package com.domaincare;

import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.model.Invoice;
import com.domaincare.persistence.ObjectStore;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BillingWorkflowTest {
    @TempDir Path directory;

    @Test
    void checkoutCombinesEligibleChargesAndPersistsPaymentHistory() throws IOException {
        ObjectStore store = new ObjectStore(directory);
        ApplicationLogic app = new ApplicationLogic(store);
        char[] password = "DomainCareDemo".toCharArray();
        LocalDate day = LocalDate.now().minusDays(1);
        app.login("reception", password);
        app.savePatient(null, "Demo Patient", day.minusYears(30), "", "1 Demo Street");
        app.savePatient(null, "Other Patient", day.minusYears(30), "", "");
        for (int index = 0; index < 5; index++) {
            var start = day.atTime(9 + index, 0);
            app.book(null, index == 3 ? 2 : 1, 1, 1, start, start.plusMinutes(30), BookingType.PHONE);
        }
        for (int id : new int[]{3001, 3002, 3004, 3005}) app.changeStatus(id, Status.CONFIRMED);
        app.changeStatus(3001, Status.CHECKED_IN);
        app.changeStatus(3002, Status.NO_SHOW);
        app.changeStatus(3003, Status.CANCELLED);
        app.changeStatus(3004, Status.NO_SHOW);
        app.changeStatus(3005, Status.NO_SHOW);
        app.login("doctor", password);
        app.changeStatus(3001, Status.IN_CONSULTATION);
        app.completeTreatment(3001, "Demo diagnosis", "Demo notes", List.of());
        assertThrows(IllegalArgumentException.class, app::invoices);

        app.login("reception", password);
        BigDecimal zero = new BigDecimal("0.00");
        BigDecimal fee = new BigDecimal("1200.00");
        BigDecimal penalty = new BigDecimal("50.00");
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3001, null, fee, penalty));
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3001, 3003, fee, penalty));
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3001, 3004, fee, penalty));
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3003, null, zero, penalty));
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3002, null, fee, penalty));
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3001, null, new BigDecimal("1.001"), zero));
        app.issueInvoice(3001, 3002, fee, penalty);
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3001, null, fee, zero));
        assertThrows(IllegalArgumentException.class, () -> app.issueInvoice(3002, null, zero, penalty));
        assertEquals(List.of(3005, 3004), app.checkoutAppointments().stream()
                .map(ApplicationLogic.CheckoutEntry::appointmentId).toList());
        app.issueInvoice(3005, null, zero, penalty);
        assertEquals("Unpaid", app.invoices().get(1).status());
        assertEquals(penalty, app.invoices().get(1).total());

        assertThrows(IllegalArgumentException.class, () -> app.recordPayment(1001, zero));
        assertThrows(IllegalArgumentException.class, () -> app.recordPayment(1001, new BigDecimal("-1")));
        app.recordPayment(1001, new BigDecimal("1000.00"));
        Invoice partial = app.invoices().get(0);
        assertEquals("INV1001", partial.number());
        assertEquals(new BigDecimal("1250.00"), partial.total());
        assertEquals(new BigDecimal("250.00"), partial.balance());
        assertEquals("Partially paid", partial.status());
        assertThrows(IllegalArgumentException.class, () -> app.recordPayment(1001, new BigDecimal("250.01")));
        assertEquals(1, app.invoices().get(0).payments().size());
        app.recordPayment(1001, new BigDecimal("250.00"));
        app.savePatient(1, "Renamed Patient", day.minusYears(30), "", "Updated address");

        ApplicationLogic reopened = new ApplicationLogic(store);
        reopened.login("reception", password);
        Invoice paid = reopened.invoices().get(0);
        assertEquals("Paid", paid.status());
        assertEquals(zero, paid.balance());
        assertEquals(2, paid.payments().size());
        assertEquals("Demo Patient", paid.patientName());
        assertEquals("1 Demo Street", paid.mailingAddress());
        assertThrows(IllegalArgumentException.class, () -> reopened.recordPayment(1001, BigDecimal.ONE));
    }
}
