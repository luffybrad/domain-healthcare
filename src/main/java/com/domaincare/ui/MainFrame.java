package com.domaincare.ui;

import com.domaincare.ApplicationLogic;
import com.domaincare.ApplicationLogic.CheckoutEntry;
import com.domaincare.ApplicationLogic.Doctor;
import com.domaincare.ApplicationLogic.PharmacyEntry;
import com.domaincare.ApplicationLogic.Role;
import com.domaincare.ApplicationLogic.ScheduleEntry;
import com.domaincare.model.Appointment;
import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.model.DoctorSlot;
import com.domaincare.model.Invoice;
import com.domaincare.model.Patient;
import com.domaincare.model.Medicine;
import com.domaincare.model.Prescription;
import com.domaincare.model.Staff;
import com.domaincare.model.Treatment;
import com.domaincare.model.TreatmentRoom;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

public final class MainFrame extends JFrame {
    private static final DateTimeFormatter INVOICE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final ApplicationLogic logic;

    public MainFrame(ApplicationLogic logic) {
        super("DomainCare Hospital Management");
        this.logic = logic;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200, 760);
        setMinimumSize(new Dimension(1020, 620));
        setLocationRelativeTo(null);
        loginScreen();
    }

    private void loginScreen() {
        JTextField username = new JTextField(18);
        JPasswordField password = new JPasswordField(18);
        JPanel fields = form("Username", username, "Password", password);
        JButton signIn = AppTheme.button("Sign in", true);
        JLabel feedback = feedbackLabel();
        signIn.addActionListener(event -> {
            char[] entered = password.getPassword();
            try {
                workspace(logic.login(username.getText(), entered));
            } catch (IllegalArgumentException invalid) {
                feedback.setText(errorMessage(invalid));
            } finally {
                Arrays.fill(entered, '\0');
                password.setText("");
            }
        });
        JPanel panel = new JPanel(new BorderLayout());
        JPanel sidebar = new JPanel(new java.awt.GridBagLayout());
        sidebar.setPreferredSize(new Dimension(390, 0));
        sidebar.setBackground(AppTheme.NAVY);
        JPanel brand = new JPanel();
        brand.setOpaque(false);
        brand.setLayout(new BoxLayout(brand, BoxLayout.Y_AXIS));
        brand.add(heading("DomainCare", 42, Color.WHITE));
        brand.add(Box.createVerticalStrut(8));
        brand.add(heading("HOSPITAL MANAGEMENT", 13, new Color(170, 221, 221)));
        sidebar.add(brand);
        panel.add(sidebar, BorderLayout.WEST);
        JPanel center = new JPanel(new java.awt.GridBagLayout());
        center.setBackground(AppTheme.CANVAS);
        JPanel card = new JPanel(new BorderLayout(0, 22));
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(AppTheme.LINE),
                BorderFactory.createEmptyBorder(36, 42, 36, 42)));
        card.setBackground(AppTheme.SURFACE);
        fields.setOpaque(false);
        card.add(heading("Staff sign-in", 27, AppTheme.INK), BorderLayout.NORTH);
        card.add(fields, BorderLayout.CENTER);
        JPanel submission = new JPanel(new BorderLayout(0, 8));
        submission.setOpaque(false);
        submission.add(feedback, BorderLayout.NORTH);
        submission.add(signIn, BorderLayout.SOUTH);
        card.add(submission, BorderLayout.SOUTH);
        center.add(card);
        panel.add(center, BorderLayout.CENTER);
        getRootPane().setDefaultButton(signIn);
        display(panel);
        username.requestFocusInWindow();
    }

    private void workspace(Role role) {
        JTabbedPane tabs = new JTabbedPane();
        if (role == Role.RECEPTIONIST) {
            tabs.addTab("Patients", patientsPanel());
            tabs.addTab("Appointments", schedulePanel(role, true));
            tabs.addTab("Daily schedule", schedulePanel(role, false));
            tabs.addTab("Doctor availability", doctorSlotsPanel());
            tabs.addTab("Checkout", billingPanel());
        } else if (role == Role.DOCTOR) {
            tabs.addTab("Assigned appointments", schedulePanel(role, false));
        } else if (role == Role.PHARMACIST) {
            tabs.addTab("Prescriptions and stock", pharmacyPanel());
            tabs.addTab("Medicines", medicinesPanel());
        } else {
            tabs.addTab("Staff", staffPanel());
            tabs.addTab("Doctors", doctorsPanel());
            tabs.addTab("Doctor availability", doctorSlotsPanel());
            tabs.addTab("Treatment rooms", roomsPanel());
            tabs.addTab("Medicines", medicinesPanel());
            tabs.addTab("Reports", reportsPanel());
        }
        String roleName = role.name().substring(0, 1) + role.name().substring(1).toLowerCase(java.util.Locale.ROOT);
        getRootPane().setDefaultButton(null);
        display(new WorkspaceShell(tabs, logic.signedInName(), roleName, () -> {
            logic.logout();
            loginScreen();
        }));
    }

    private JPanel staffPanel() {
        JTable table = table("Staff ID", "Name", "Username", "Role", "Doctor assignment");
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        Runnable refresh = () -> {
            List<Doctor> doctors = logic.doctors();
            model.setRowCount(0);
            for (Staff staff : logic.staff()) {
                String doctor = doctors.stream().filter(item -> Integer.valueOf(item.id()).equals(staff.doctorId()))
                        .map(Doctor::name).findFirst().orElse("");
                model.addRow(new Object[] {staff.id(), staff.name(), staff.username(), staff.role(), doctor});
            }
        };
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        addButton(actions, "Add staff", () -> {
            editStaff(null, logic.doctors());
            refresh.run();
        });
        bindSelection(table, addButton(actions, "Edit staff", () -> {
            int id = (int) model.getValueAt(selectedRow(table), 0);
            Staff staff = logic.staff().stream().filter(item -> item.id() == id).findFirst().orElseThrow();
            editStaff(staff, logic.doctors());
            refresh.run();
        }));
        bindSelection(table, addButton(actions, "Delete staff", () -> {
            int id = (int) model.getValueAt(selectedRow(table), 0);
            if (confirmDelete("staff #" + id)) logic.deleteStaff(id);
            refresh.run();
        }));
        refresh.run();
        JPanel panel = listing(actions, table);
        refreshWhenShown(panel, refresh);
        return panel;
    }

    private void editStaff(Staff existing, List<Doctor> doctors) throws IOException {
        editStaff(existing, doctors, null);
    }

    private void editStaff(Staff existing, List<Doctor> doctors, Doctor assignedDoctor) throws IOException {
        JTextField name = new JTextField(existing != null ? existing.name()
                : assignedDoctor == null ? "" : assignedDoctor.name(), 24);
        JTextField username = new JTextField(existing == null ? "" : existing.username());
        JComboBox<Role> role = new JComboBox<>(Role.values());
        JComboBox<Doctor> doctor = new JComboBox<>(doctors.toArray(Doctor[]::new));
        doctor.setSelectedIndex(-1);
        JPasswordField password = new JPasswordField();
        if (existing != null) {
            role.setSelectedItem(existing.role());
            doctors.stream().filter(item -> Integer.valueOf(item.id()).equals(existing.doctorId()))
                    .findFirst().ifPresent(doctor::setSelectedItem);
        }
        if (assignedDoctor != null) {
            role.setSelectedItem(Role.DOCTOR);
            role.setEnabled(false);
            doctor.setSelectedItem(assignedDoctor);
        }
        doctor.setEnabled(assignedDoctor == null && role.getSelectedItem() == Role.DOCTOR);
        role.addActionListener(event -> doctor.setEnabled(assignedDoctor == null && role.getSelectedItem() == Role.DOCTOR));
        JPanel fields = form("Staff ID", new JLabel(existing == null ? "Assigned on save" : String.valueOf(existing.id())),
                "Full name", name, "Username", username, "Role", role, "Doctor assignment", doctor,
                existing == null ? "Password" : "New password (optional)", password);
        try {
            editDialog(existing == null ? "Add staff" : "Edit staff", fields, () -> {
                char[] entered = password.getPassword();
                Doctor selected = (Doctor) doctor.getSelectedItem();
                try {
                    logic.saveStaff(existing == null ? null : existing.id(), name.getText(), username.getText(),
                            (Role) role.getSelectedItem(), selected == null ? null : selected.id(), entered);
                } finally {
                    Arrays.fill(entered, '\0');
                }
            });
        } finally {
            password.setText("");
        }
    }

    private JPanel doctorsPanel() {
        return catalog("Doctor", new String[] {"Doctor ID", "Name", "Department", "Specialty", "Staff ID", "Username"},
                logic::doctors, doctor -> {
                    Staff account = logic.staff().stream()
                            .filter(staff -> Integer.valueOf(doctor.id()).equals(staff.doctorId()))
                            .findFirst().orElse(null);
                    return new Object[] {doctor.id(), doctor.name(), doctor.department(), doctor.specialty(),
                        account == null ? "" : account.id(), account == null ? "" : account.username()};
                }, this::editDoctor, doctor -> logic.deleteDoctor(doctor.id()), "Manage sign-in", doctor -> {
                    Staff account = logic.staff().stream()
                            .filter(staff -> Integer.valueOf(doctor.id()).equals(staff.doctorId()))
                            .findFirst().orElse(null);
                    editStaff(account, logic.doctors(), doctor);
                });
    }

    private void editDoctor(Doctor current) throws IOException {
        JTextField name = new JTextField(current == null ? "" : current.name(), 24);
        JTextField department = new JTextField(current == null ? "" : current.department());
        JTextField specialty = new JTextField(current == null ? "" : current.specialty());
        editDialog("Doctor details", form("Name", name, "Department", department, "Medical specialty", specialty),
                () -> logic.saveDoctor(current == null ? null : current.id(), name.getText(),
                        department.getText(), specialty.getText()));
    }

    private JPanel doctorSlotsPanel() {
        return catalog("Availability", new String[] {"Slot ID", "Doctor", "Date", "Start", "End", "Available"},
                logic::doctorSlots, slot -> new Object[] {slot.id(), logic.doctors().stream()
                    .filter(doctor -> doctor.id() == slot.doctorId()).findFirst().orElseThrow().name(),
                    slot.date(), slot.start(), slot.end(), slot.available() ? "Yes" : "No"},
                this::editDoctorSlot, slot -> logic.deleteDoctorSlot(slot.id()));
    }

    private void editDoctorSlot(DoctorSlot current) throws IOException {
        JComboBox<Doctor> doctors = new JComboBox<>(logic.doctors().toArray(Doctor[]::new));
        if (current != null) {
            logic.doctors().stream().filter(doctor -> doctor.id() == current.doctorId())
                    .findFirst().ifPresent(doctors::setSelectedItem);
        }
        JTextField date = new JTextField(current == null ? LocalDate.now().toString() : current.date().toString(), 14);
        JTextField start = new JTextField(current == null ? "09:00" : current.start().toString());
        JTextField end = new JTextField(current == null ? "09:30" : current.end().toString());
        JCheckBox available = new JCheckBox("Available", current == null || current.available());
        editDialog("Doctor availability", form("Doctor", doctors, "Date (YYYY-MM-DD)", date,
                "Start (HH:mm)", start, "End (HH:mm)", end, "Slot availability", available), () -> {
                    Doctor doctor = (Doctor) doctors.getSelectedItem();
                    if (doctor == null) throw new IllegalArgumentException("Add a doctor before creating availability.");
                    logic.saveDoctorSlot(current == null ? null : current.id(), doctor.id(),
                            LocalDate.parse(date.getText().trim()), LocalTime.parse(start.getText().trim()),
                            LocalTime.parse(end.getText().trim()), available.isSelected());
                });
    }

    private JPanel roomsPanel() {
        return catalog("Room", new String[] {"Room ID", "Name", "Status", "Available"}, logic::rooms,
                room -> new Object[] {room.id(), room.name(), room.status(), room.available() ? "Yes" : "No"},
                this::editRoom, room -> logic.deleteRoom(room.id()));
    }

    private void editRoom(TreatmentRoom current) throws IOException {
        JTextField name = new JTextField(current == null ? "" : current.name(), 24);
        JComboBox<TreatmentRoom.Status> status = new JComboBox<>(TreatmentRoom.Status.values());
        if (current != null) status.setSelectedItem(current.status());
        JCheckBox available = new JCheckBox("Available", current == null || !current.unavailable());
        editDialog("Treatment room", form("Name", name, "Status", status, "Availability", available),
                () -> logic.saveRoom(current == null ? null : current.id(), name.getText(),
                        (TreatmentRoom.Status) status.getSelectedItem(), available.isSelected()));
    }

    private JPanel medicinesPanel() {
        return catalog("Medicine", new String[] {"Medicine ID", "Name", "Stock quantity", "Unit price"},
                logic::medicines, MainFrame::medicineRow, this::editMedicine,
                medicine -> logic.deleteMedicine(medicine.id()));
    }

    private static Object[] medicineRow(Medicine medicine) {
        return new Object[] {medicine.id(), medicine.name(), medicine.stock(), medicine.unitPrice()};
    }

    private void editMedicine(Medicine current) throws IOException {
        JTextField name = new JTextField(current == null ? "" : current.name(), 24);
        JSpinner stock = new JSpinner(new SpinnerNumberModel(current == null ? 0 : current.stock(),
                0, Integer.MAX_VALUE, 1));
        JTextField price = new JTextField(current == null ? "0.00" : current.unitPrice().toPlainString());
        editDialog("Medicine details", form("Name", name, "Stock quantity", stock, "Unit price", price), () -> {
            try {
                stock.commitEdit();
            } catch (java.text.ParseException invalid) {
                throw new IllegalArgumentException("Enter a nonnegative whole stock quantity.");
            }
            logic.saveMedicine(current == null ? null : current.id(), name.getText(),
                    (int) stock.getValue(), parseMoney(price.getText()));
        });
    }

    private <T> JPanel catalog(String label, String[] columns, Supplier<List<T>> records,
            Function<T, Object[]> cells, RecordAction<T> edit, RecordAction<T> delete) {
        return catalog(label, columns, records, cells, edit, delete, null, null);
    }

    private <T> JPanel catalog(String label, String[] columns, Supplier<List<T>> records,
            Function<T, Object[]> cells, RecordAction<T> edit, RecordAction<T> delete,
            String extraLabel, RecordAction<T> extraAction) {
        JTable table = table(columns);
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        JTextField query = new JTextField(18);
        List<T> displayed = new ArrayList<>();
        Runnable refresh = () -> {
            String term = query.getText().trim().toLowerCase(java.util.Locale.ROOT);
            displayed.clear();
            model.setRowCount(0);
            for (T record : records.get()) {
                Object[] row = cells.apply(record);
                if (Arrays.stream(row).anyMatch(cell -> String.valueOf(cell)
                        .toLowerCase(java.util.Locale.ROOT).contains(term))) {
                    displayed.add(record);
                    model.addRow(row);
                }
            }
        };
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JPanel filter = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JLabel filterLabel = new JLabel("Find " + label.toLowerCase(java.util.Locale.ROOT));
        filterLabel.setLabelFor(query);
        filter.add(filterLabel);
        filter.add(query);
        liveSearch(query, refresh);
        addButton(actions, "Add", () -> { edit.run(null); refresh.run(); });
        bindSelection(table, addButton(actions, "Edit", () -> { edit.run(displayed.get(selectedRow(table))); refresh.run(); }));
        if (extraAction != null) {
            bindSelection(table, addButton(actions, extraLabel,
                    () -> { extraAction.run(displayed.get(selectedRow(table))); refresh.run(); }));
        }
        bindSelection(table, addButton(actions, "Delete", () -> {
            int row = selectedRow(table);
            if (confirmDelete(label + " #" + model.getValueAt(row, 0))) {
                delete.run(displayed.get(row));
                refresh.run();
            }
        }));
        addButton(filter, "Clear search", () -> { query.setText(""); refresh.run(); });
        JPanel panel = listing(stackControls(filter, actions), table);
        refreshWhenShown(panel, refresh);
        return panel;
    }

    private boolean confirmDelete(String record) {
        return JOptionPane.showConfirmDialog(this, "Delete " + record + "?", "Delete record",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private enum ReportType {
        APPOINTMENTS("Appointments"), NO_SHOWS("No-shows"), REVENUE("Revenue"), MEDICINES("Medicines");

        private final String label;

        ReportType(String label) { this.label = label; }

        @Override public String toString() { return label; }
    }

    private JPanel reportsPanel() {
        LocalDate today = LocalDate.now();
        JTextField from = new JTextField(today.withDayOfMonth(1).toString(), 10);
        JTextField through = new JTextField(today.toString(), 10);
        JComboBox<ReportType> type = new JComboBox<>(ReportType.values());
        JTable table = table();
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        JLabel summary = new JLabel();
        JLabel heading = new JLabel();
        class ReportsView {
            void generate() {
                ReportType report = (ReportType) type.getSelectedItem();
                if (report == ReportType.MEDICINES) {
                    List<Medicine> medicines = logic.medicines();
                    model.setRowCount(0);
                    model.setColumnIdentifiers(new String[] {"Medicine ID", "Name", "Stock quantity", "Unit price"});
                    medicines.forEach(medicine -> model.addRow(medicineRow(medicine)));
                    heading.setText("Medicines report   " + LocalDate.now());
                    summary.setText(medicines.size() + " medicine record(s)");
                    return;
                }
                LocalDate start = LocalDate.parse(from.getText().trim());
                LocalDate end = LocalDate.parse(through.getText().trim());
                if (report == ReportType.REVENUE) {
                    var rows = logic.revenueReport(start, end);
                    model.setRowCount(0);
                    model.setColumnIdentifiers(new String[] {"Date", "Amount invoiced", "Payments received"});
                    BigDecimal invoiced = BigDecimal.ZERO.setScale(2);
                    BigDecimal received = BigDecimal.ZERO.setScale(2);
                    for (var row : rows) {
                        model.addRow(new Object[] {row.date(), row.invoiced(), row.received()});
                        invoiced = invoiced.add(row.invoiced());
                        received = received.add(row.received());
                    }
                    summary.setText("Invoiced: " + invoiced + "    Payments received: " + received);
                } else {
                    var rows = logic.appointmentReport(start, end, report == ReportType.NO_SHOWS);
                    model.setRowCount(0);
                    model.setColumnIdentifiers(new String[] {"Appointment", "Scheduled for", "Doctor",
                        "Department", "Room", "Booking type", "Status"});
                    for (var row : rows) {
                        model.addRow(new Object[] {row.id(), INVOICE_DATE.format(row.start()), row.doctor(),
                            row.department(), row.room(), row.bookingType(), row.status()});
                    }
                    summary.setText(rows.size() + (report == ReportType.NO_SHOWS ? " no-show(s)" : " appointment(s)"));
                }
                heading.setText(report + " report   " + start + " to " + end);
            }
        }
        ReportsView view = new ReportsView();
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        actions.add(type);
        actions.add(new JLabel("From (YYYY-MM-DD)"));
        actions.add(from);
        actions.add(new JLabel("Through"));
        actions.add(through);
        type.addActionListener(event -> {
            boolean usesDates = type.getSelectedItem() != ReportType.MEDICINES;
            from.setEnabled(usesDates);
            through.setEnabled(usesDates);
        });
        addButton(actions, "Generate", view::generate);
        addButton(actions, "Print report", () -> {
            try {
                table.print(JTable.PrintMode.FIT_WIDTH, new MessageFormat(heading.getText()),
                        new MessageFormat(summary.getText() + "   Page {0}"));
            } catch (java.awt.print.PrinterException error) {
                throw new IOException("Could not print the report: " + error.getMessage(), error);
            }
        });
        view.generate();
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(heading, BorderLayout.WEST);
        footer.add(summary, BorderLayout.EAST);
        JPanel panel = listing(actions, table);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel patientsPanel() {
        JTextField search = new JTextField(22);
        JTable table = table("ID", "Patient", "Date of birth", "Phone", "Mailing address", "Patient number", "Email");
        table.getColumnModel().getColumn(0).setPreferredWidth(42);
        table.getColumnModel().getColumn(1).setPreferredWidth(135);
        table.getColumnModel().getColumn(4).setPreferredWidth(155);
        table.getColumnModel().getColumn(5).setPreferredWidth(120);
        table.getColumnModel().getColumn(6).setPreferredWidth(230);
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        Runnable refresh = () -> {
            model.setRowCount(0);
            logic.patients(search.getText()).forEach(patient -> model.addRow(new Object[] {
                patient.id(), patient.name(), patient.birthDate(), patient.phone(), patient.address(),
                patient.patientNumber(), patient.email()
            }));
        };
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JPanel filter = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JLabel searchLabel = new JLabel("Name, number, email or phone");
        searchLabel.setLabelFor(search);
        filter.add(searchLabel);
        filter.add(search);
        addButton(filter, "Clear search", () -> { search.setText(""); refresh.run(); });
        liveSearch(search, refresh);
        addButton(actions, "Register patient", () -> {
            editPatient(null);
            refresh.run();
        });
        JLabel bookingFeedback = heading("", 13, AppTheme.TEAL);
        bookingFeedback.setVisible(false);
        bindSelection(table, addButton(actions, "Book for patient", () -> {
            Patient patient = selectedPatient(table, model);
            LocalDate date = editAppointment(null, LocalDate.now(), patient);
            if (date != null) {
                bookingFeedback.setText("Booked " + patient.name() + " for " + date);
                bookingFeedback.setVisible(true);
            }
        }));
        bindSelection(table, addButton(actions, "Edit patient", () -> {
            editPatient(selectedPatient(table, model));
            refresh.run();
        }));
        bindSelection(table, addButton(actions, "Delete patient", () -> {
            int id = (int) model.getValueAt(selectedRow(table), 0);
            if (confirmDelete("patient #" + id)) logic.deletePatient(id);
            refresh.run();
        }));
        refresh.run();
        JPanel controls = new JPanel(new BorderLayout(0, 4));
        controls.add(stackControls(filter, actions), BorderLayout.NORTH);
        controls.add(bookingFeedback, BorderLayout.SOUTH);
        JPanel panel = listing(controls, table);
        refreshWhenShown(panel, refresh);
        return panel;
    }

    private Patient selectedPatient(JTable table, DefaultTableModel model) {
        int id = (int) model.getValueAt(selectedRow(table), 0);
        return logic.patients(Integer.toString(id)).stream()
                .filter(patient -> patient.id() == id).findFirst().orElseThrow();
    }

    private void editPatient(Patient existing) throws IOException {
        JTextField name = new JTextField(existing == null ? "" : existing.name(), 24);
        JTextField birth = new JTextField(existing == null ? "" : existing.birthDate().toString());
        JTextField phone = new JTextField(existing == null ? "" : existing.phone());
        JTextField address = new JTextField(existing == null ? "" : existing.address());
        JTextField number = new JTextField(existing == null ? "" : existing.patientNumber());
        JTextField email = new JTextField(existing == null ? "" : existing.email());
        JPanel form = form("Full name", name, "Date of birth (YYYY-MM-DD)", birth,
                "Phone", phone, "Mailing address", address, "Patient number (optional)", number, "Email", email);
        editDialog("Patient details", form, () -> logic.savePatient(
                existing == null ? null : existing.id(), name.getText(), LocalDate.parse(birth.getText().trim()),
                phone.getText(), address.getText(), number.getText(), email.getText()));
    }

    private JPanel schedulePanel(Role role, boolean manage) {
        JTextField day = new JTextField(LocalDate.now().toString(), 10);
        JTable table = table("ID", "Start", "End", "Patient", "Date of birth",
                "Doctor", "Room", "Type", "Status", "Reason", "Minutes");
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JLabel dateLabel = new JLabel("Date (YYYY-MM-DD)");
        dateLabel.setLabelFor(day);
        filters.add(dateLabel);
        filters.add(day);
        class ScheduleView {
            private List<ScheduleEntry> entries = List.of();
            private LocalDate displayedDate = LocalDate.now();

            void refresh() {
                displayedDate = LocalDate.parse(day.getText().trim());
                reload();
            }

            void reload() {
                Integer previous = table.getSelectedRow() < 0 ? null : selection().appointment().id();
                entries = logic.schedule(displayedDate, manage);
                model.setRowCount(0);
                for (ScheduleEntry entry : entries) {
                    Appointment appointment = entry.appointment();
                    model.addRow(new Object[] {appointment.id(), appointment.start().toLocalTime(),
                        appointment.end().toLocalTime(), entry.patient().name(), entry.patient().birthDate(),
                        entry.doctor().name(), entry.room().name(), appointment.type(), appointment.status(),
                        appointment.reason(), java.time.Duration.between(appointment.start(), appointment.end()).toMinutes()});
                }
                if (previous != null) {
                    for (int row = 0; row < entries.size(); row++) {
                        if (entries.get(row).appointment().id() == previous) {
                            int index = table.convertRowIndexToView(row);
                            if (index >= 0) table.setRowSelectionInterval(index, index);
                            break;
                        }
                    }
                }
            }

            ScheduleEntry selection() {
                return entries.get(selectedRow(table));
            }

            void showDay(LocalDate date) {
                day.setText(date.toString());
                refresh();
            }
        }
        ScheduleView view = new ScheduleView();
        day.addActionListener(event -> attempt(view::refresh));
        addButton(filters, "Go", view::refresh);
        addButton(filters, "Previous day", () -> view.showDay(view.displayedDate.minusDays(1)));
        addButton(filters, "Today", () -> view.showDay(LocalDate.now()));
        addButton(filters, "Next day", () -> view.showDay(view.displayedDate.plusDays(1)));
        if (manage) {
            addButton(actions, "Book", () -> {
                LocalDate saved = editAppointment(null, LocalDate.parse(day.getText().trim()));
                if (saved != null) day.setText(saved.toString());
                view.refresh();
            });
            bindSelection(table, addButton(actions, "Reschedule", () -> {
                ScheduleEntry selected = view.selection();
                LocalDate saved = editAppointment(selected, selected.appointment().start().toLocalDate());
                if (saved != null) day.setText(saved.toString());
                view.refresh();
            }), () -> {
                Status status = view.selection().appointment().status();
                return status == Status.BOOKED || status == Status.CONFIRMED;
            });
            bindSelection(table, addButton(actions, "Change status", () -> {
                int id = view.selection().appointment().id();
                List<Status> choices = logic.availableStatusChanges(id);
                JComboBox<Status> status = new JComboBox<>(choices.toArray(Status[]::new));
                status.setRenderer((list, value, index, selected, focused) -> {
                    JLabel text = (JLabel) new DefaultListCellRenderer()
                            .getListCellRendererComponent(list, value, index, selected, focused);
                    if (value != null) text.setText(AppTheme.humanize(value));
                    return text;
                });
                editDialog("Appointment status", form("New status", status),
                        () -> logic.changeStatus(id, (Status) status.getSelectedItem()));
                view.refresh();
            }), () -> !logic.availableStatusChanges(view.selection().appointment().id()).isEmpty());
        } else if (role == Role.DOCTOR) {
            bindSelection(table, addButton(actions, "Start consultation", () -> {
                logic.changeStatus(view.selection().appointment().id(), Status.IN_CONSULTATION);
                view.refresh();
            }), () -> logic.availableStatusChanges(view.selection().appointment().id()).contains(Status.IN_CONSULTATION));
            bindSelection(table, addButton(actions, "Record treatment", () -> {
                ScheduleEntry selected = view.selection();
                if (selected.appointment().status() != Status.IN_CONSULTATION) {
                    throw new IllegalArgumentException("Select an appointment in consultation.");
                }
                editTreatment(selected);
                view.refresh();
            }), () -> view.selection().appointment().status() == Status.IN_CONSULTATION);
            bindSelection(table, addButton(actions, "View completed treatment", () -> {
                Treatment treatment = logic.completedTreatment(view.selection().appointment().id());
                String prescription = treatment.prescription() == null ? "No prescription"
                        : prescriptionText(treatment.prescription(), false);
                showText("Completed treatment", "Diagnosis: " + treatment.diagnosis()
                        + "\n\nTreatment notes: " + treatment.notes() + "\n\n" + prescription);
            }), () -> view.selection().appointment().status() == Status.COMPLETED);
            bindSelection(table, addButton(actions, "Prescription", () -> {
                ScheduleEntry entry = view.selection();
                int id = entry.appointment().id();
                Prescription existing = logic.assignedPrescription(id);
                if (existing != null) {
                    showText("Prescription for " + entry.patient().name(), prescriptionText(existing, false));
                    return;
                }
                if (entry.appointment().status() != Status.IN_CONSULTATION
                        && entry.appointment().status() != Status.COMPLETED) {
                    throw new IllegalArgumentException("Select a consultation in progress or a completed appointment.");
                }
                var editor = new PrescriptionEditor();
                editDialog("Prescription for " + entry.patient().name(), editor.panel(),
                        () -> logic.issuePrescription(id, editor.items, editor.instructions.getText()));
            }), () -> {
                Status status = view.selection().appointment().status();
                return status == Status.IN_CONSULTATION || status == Status.COMPLETED;
            });
        }
        view.refresh();
        JPanel panel = listing(stackControls(filters, actions), table);
        refreshWhenShown(panel, view::reload);
        return panel;
    }

    private void editTreatment(ScheduleEntry entry) throws IOException {
        JTextField diagnosis = new JTextField(30);
        JTextArea notes = new JTextArea(4, 32);
        notes.setLineWrap(true);
        notes.setWrapStyleWord(true);
        var editor = new PrescriptionEditor();
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(form("Diagnosis", diagnosis, "Treatment notes", new JScrollPane(notes)), BorderLayout.NORTH);
        if (logic.assignedPrescription(entry.appointment().id()) == null) {
            panel.add(editor.panel(), BorderLayout.CENTER);
        }
        editDialog("Complete treatment for " + entry.patient().name(), panel,
                () -> logic.completeTreatment(entry.appointment().id(), diagnosis.getText(), notes.getText(),
                        editor.items, editor.instructions.getText()));
    }

    private final class PrescriptionEditor {
        private final JTextField instructions = new JTextField(30);
        private final List<Prescription.Item> items = new ArrayList<>();

        JPanel panel() {
            JTable table = table("Medicine", "Instructions", "Quantity", "Dosage", "Duration");
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
            addButton(actions, "Add medicine", () -> {
                JComboBox<Medicine> medicine = new JComboBox<>(logic.medicines().toArray(Medicine[]::new));
                JTextField instructions = new JTextField(24);
                JSpinner quantity = new JSpinner(new SpinnerNumberModel(1, 1, Integer.MAX_VALUE, 1));
                JTextField dosage = new JTextField(16);
                JTextField duration = new JTextField(16);
                editDialog("Prescribed medicine",
                        form("Medicine", medicine, "Directions", instructions, "Quantity", quantity,
                                "Dosage", dosage, "Duration", duration), () -> {
                            try {
                                quantity.commitEdit();
                            } catch (java.text.ParseException invalid) {
                                throw new IllegalArgumentException("Enter a positive whole quantity.");
                            }
                            Medicine selected = (Medicine) medicine.getSelectedItem();
                            if (selected == null || instructions.getText().isBlank()
                                    || dosage.getText().isBlank() || duration.getText().isBlank()) {
                                throw new IllegalArgumentException("Select a medicine and enter directions, dosage and duration.");
                            }
                            int units = (int) quantity.getValue();
                            items.add(new Prescription.Item(selected.id(), instructions.getText().trim(), units,
                                    dosage.getText().trim(), duration.getText().trim()));
                            model.addRow(new Object[] {selected.name(), instructions.getText().trim(), units,
                                dosage.getText().trim(), duration.getText().trim()});
                        });
            });
            bindSelection(table, addButton(actions, "Remove medicine", () -> {
                int row = selectedRow(table);
                items.remove(row);
                model.removeRow(row);
            }));
            table.setPreferredScrollableViewportSize(new java.awt.Dimension(550, 110));
            JPanel panel = new JPanel(new BorderLayout());
            panel.add(form("Prescription instructions (optional)", instructions), BorderLayout.NORTH);
            panel.add(listing(actions, table), BorderLayout.CENTER);
            return panel;
        }
    }

    private JPanel pharmacyPanel() {
        JTable prescriptions = table("Appointment", "Patient", "Doctor", "Status", "Dispensed at");
        JTable stock = table("Medicine", "Available units");
        DefaultTableModel prescriptionModel = (DefaultTableModel) prescriptions.getModel();
        DefaultTableModel stockModel = (DefaultTableModel) stock.getModel();
        class PharmacyView {
            private List<PharmacyEntry> entries = List.of();

            void refresh() {
                entries = logic.prescriptions();
                prescriptionModel.setRowCount(0);
                for (PharmacyEntry entry : entries) {
                    LocalDateTime dispensedAt = entry.prescription().dispensedAt();
                    prescriptionModel.addRow(new Object[] {entry.appointmentId(), entry.patient(), entry.doctor(),
                        dispensedAt == null ? "Pending" : "Dispensed", dispensedAt});
                }
                stockModel.setRowCount(0);
                logic.medicines().forEach(medicine -> stockModel.addRow(new Object[] {
                    medicine.name(), medicine.stock()
                }));
            }

            PharmacyEntry selection() {
                return entries.get(selectedRow(prescriptions));
            }
        }
        PharmacyView view = new PharmacyView();
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bindSelection(prescriptions, addButton(actions, "View prescription", () -> {
            PharmacyEntry entry = view.selection();
            showText("Prescription for " + entry.patient(), prescriptionText(entry.prescription(), true));
        }));
        bindSelection(prescriptions, addButton(actions, "Dispense prescription", () -> {
            PharmacyEntry entry = view.selection();
            if (entry.prescription().dispensedAt() != null) {
                throw new IllegalArgumentException("This prescription has already been dispensed.");
            }
            int choice = JOptionPane.showConfirmDialog(this,
                    "Record dispensing for " + entry.patient() + "?\n\n"
                    + prescriptionText(entry.prescription(), true), "Dispense prescription",
                    JOptionPane.OK_CANCEL_OPTION);
            if (choice == JOptionPane.OK_OPTION) {
                logic.dispense(entry.appointmentId());
                view.refresh();
            }
        }), () -> view.selection().prescription().dispensedAt() == null);
        view.refresh();
        JPanel panel = listing(actions, prescriptions);
        JPanel inventory = new JPanel(new BorderLayout(0, 6));
        inventory.add(new JLabel("Medicine stock"), BorderLayout.NORTH);
        stock.setPreferredScrollableViewportSize(new java.awt.Dimension(600, 110));
        inventory.add(new JScrollPane(stock), BorderLayout.CENTER);
        panel.add(inventory, BorderLayout.SOUTH);
        refreshWhenShown(panel, view::refresh);
        return panel;
    }

    private String prescriptionText(Prescription prescription, boolean showStock) {
        List<Medicine> medicines = logic.medicines();
        StringBuilder text = new StringBuilder();
        if (prescription.prescribedAt() != null) {
            text.append("Prescribed ").append(INVOICE_DATE.format(prescription.prescribedAt())).append("\n");
        }
        if (!prescription.instructions().isBlank()) text.append(prescription.instructions()).append("\n\n");
        for (Prescription.Item item : prescription.items()) {
            Medicine medicine = medicines.stream().filter(record -> record.id() == item.medicineId())
                    .findFirst().orElseThrow();
            text.append(medicine.name()).append(" — ").append(item.quantity()).append(" units");
            if (showStock) text.append(" (").append(medicine.stock()).append(" in stock)");
            if (!item.dosage().isBlank()) text.append("\nDosage: ").append(item.dosage());
            if (!item.duration().isBlank()) text.append("\nDuration: ").append(item.duration());
            text.append("\n").append(item.instructions()).append("\n\n");
        }
        return text.toString().stripTrailing();
    }

    private void showText(String title, String text) {
        JTextArea content = new JTextArea(text, 12, 45);
        content.setEditable(false);
        content.setLineWrap(true);
        content.setWrapStyleWord(true);
        content.setCaretPosition(0);
        JOptionPane.showMessageDialog(this, new JScrollPane(content), title, JOptionPane.INFORMATION_MESSAGE);
    }

    private JPanel billingPanel() {
        JTable table = table("Invoice", "Patient", "Issued", "Medical fee", "Penalty",
                "Total", "Paid", "Balance", "Status");
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        JLabel totalBalance = heading("", 15, AppTheme.INK);
        JLabel openInvoices = heading("", 13, AppTheme.MUTED);
        class BillingView {
            private List<Invoice> invoices = List.of();

            void refresh() {
                invoices = logic.invoices();
                BigDecimal outstanding = invoices.stream().map(Invoice::balance)
                        .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
                totalBalance.setText("Outstanding balance   " + outstanding.toPlainString());
                long open = invoices.stream().filter(invoice -> invoice.balance().signum() > 0).count();
                openInvoices.setText(open + (open == 1 ? " invoice awaiting payment" : " invoices awaiting payment"));
                model.setRowCount(0);
                for (Invoice invoice : invoices) {
                    model.addRow(new Object[] {invoice.number(), invoice.patientName(),
                        INVOICE_DATE.format(invoice.issuedAt()), invoice.medicalFee(), invoice.penalty(),
                        invoice.total(), invoice.paid(), invoice.balance(), invoice.status()});
                }
            }

            Invoice selection() {
                return invoices.get(selectedRow(table));
            }
        }
        BillingView view = new BillingView();
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        addButton(actions, "Issue invoice", () -> {
            issueInvoice();
            view.refresh();
        });
        bindSelection(table, addButton(actions, "View or print invoice", () -> viewInvoice(view.selection())));
        bindSelection(table, addButton(actions, "Record payment", () -> {
            Invoice invoice = view.selection();
            if (invoice.balance().signum() == 0) {
                throw new IllegalArgumentException("This invoice is fully paid.");
            }
            JTextField amount = new JTextField(14);
            boolean saved = editDialog("Payment for " + invoice.number(),
                    form("Outstanding balance", new JLabel(invoice.balance().toPlainString()), "Amount received", amount),
                    () -> logic.recordPayment(invoice.id(), parseMoney(amount.getText())));
            if (saved) view.refresh();
        }), () -> view.selection().balance().signum() > 0);
        view.refresh();
        JPanel summary = new JPanel(new BorderLayout(8, 0));
        summary.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(AppTheme.LINE),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        summary.setBackground(AppTheme.SURFACE);
        summary.add(totalBalance, BorderLayout.WEST);
        summary.add(openInvoices, BorderLayout.EAST);
        JPanel controls = new JPanel(new BorderLayout(0, 7));
        actions.setOpaque(false);
        controls.add(summary, BorderLayout.NORTH);
        controls.add(actions, BorderLayout.SOUTH);
        return listing(controls, table);
    }

    private void issueInvoice() throws IOException {
        List<CheckoutEntry> eligible = logic.checkoutAppointments();
        if (eligible.isEmpty()) {
            throw new IllegalArgumentException("No completed appointments or recorded no-shows are awaiting an invoice.");
        }
        CheckoutEntry selected = (CheckoutEntry) JOptionPane.showInputDialog(this,
                "Select an appointment", "Issue invoice", JOptionPane.PLAIN_MESSAGE,
                null, eligible.toArray(), eligible.get(0));
        if (selected == null) return;

        boolean standalonePenalty = selected.status() == Status.NO_SHOW;
        JTextField fee = new JTextField(standalonePenalty ? "0.00" : "", 14);
        fee.setEditable(!standalonePenalty);
        JTextField penalty = new JTextField(standalonePenalty ? "" : "0.00", 14);
        JComboBox<Object> missedAppointment = new JComboBox<>();
        missedAppointment.addItem("No penalty");
        eligible.stream().filter(entry -> entry.status() == Status.NO_SHOW
                && entry.patientId() == selected.patientId()).forEach(missedAppointment::addItem);
        JLabel total = new JLabel();
        javax.swing.event.DocumentListener updateTotal = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent event) { update(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent event) { update(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent event) { update(); }

            private void update() {
                try {
                    total.setText(parseMoney(fee.getText()).add(parseMoney(penalty.getText())).toPlainString());
                } catch (IllegalArgumentException invalid) {
                    total.setText("Enter an amount");
                }
            }
        };
        fee.getDocument().addDocumentListener(updateTotal);
        penalty.getDocument().addDocumentListener(updateTotal);
        updateTotal.changedUpdate(null);
        JPanel fields = form("Patient", new JLabel(selected.patientName()), "Medical fee", fee,
                "No-show appointment", standalonePenalty ? new JLabel("#" + selected.appointmentId()) : missedAppointment,
                "No-show penalty", penalty, "Total", total);
        editDialog("Issue invoice", fields, () -> {
            Integer noShowId = missedAppointment.getSelectedItem() instanceof CheckoutEntry missed
                    ? missed.appointmentId() : null;
            logic.issueInvoice(selected.appointmentId(), noShowId, parseMoney(fee.getText()),
                    parseMoney(penalty.getText()));
        });
    }

    private void viewInvoice(Invoice invoice) throws IOException {
        StringBuilder text = new StringBuilder("DomainCare Hospital\nInvoice ")
                .append(invoice.number()).append("\nIssued: ").append(INVOICE_DATE.format(invoice.issuedAt()))
                .append("\n\nBill to: ").append(invoice.patientName()).append('\n')
                .append(invoice.mailingAddress()).append("\n\nAppointment: #").append(invoice.appointmentId())
                .append("\nMedical fee: ").append(invoice.medicalFee());
        if (invoice.noShowAppointmentId() != null) {
            text.append("\nNo-show penalty (#").append(invoice.noShowAppointmentId()).append("): ")
                    .append(invoice.penalty());
        }
        text.append("\nTotal: ").append(invoice.total()).append("\nPaid: ").append(invoice.paid())
                .append("\nBalance due: ").append(invoice.balance()).append("\nStatus: ").append(invoice.status());
        for (Invoice.Payment payment : invoice.payments()) {
            text.append("\nPayment · ").append(INVOICE_DATE.format(payment.receivedAt()))
                    .append(" · ").append(payment.amount());
        }
        JTextArea content = new JTextArea(text.toString(), 18, 55);
        content.setEditable(false);
        content.setLineWrap(true);
        content.setWrapStyleWord(true);
        content.setCaretPosition(0);
        Object[] options = {"Print", "Close"};
        if (JOptionPane.showOptionDialog(this, new JScrollPane(content), invoice.number(),
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]) == 0) {
            try {
                content.print();
            } catch (java.awt.print.PrinterException error) {
                throw new IOException("Could not print the invoice: " + error.getMessage(), error);
            }
        }
    }

    private static BigDecimal parseMoney(String input) {
        String amount = input.trim();
        if (!amount.matches("[0-9]{1,9}(\\.[0-9]{1,2})?")) {
            throw new IllegalArgumentException("Enter an amount such as 1200.00, with up to two decimal places.");
        }
        return new BigDecimal(amount).setScale(2);
    }

    private LocalDate editAppointment(ScheduleEntry existing, LocalDate date) throws IOException {
        return editAppointment(existing, date, null);
    }

    private LocalDate editAppointment(ScheduleEntry existing, LocalDate date, Patient selectedPatient) throws IOException {
        JComboBox<Patient> patient = new JComboBox<>(logic.patients("").toArray(Patient[]::new));
        if (patient.getItemCount() == 0) {
            throw new IllegalArgumentException("Register the patient before booking.");
        }
        if (selectedPatient != null) patient.setSelectedItem(selectedPatient);
        JComboBox<Doctor> doctor = new JComboBox<>(logic.doctors().toArray(Doctor[]::new));
        JComboBox<TreatmentRoom> room = new JComboBox<>(logic.rooms().toArray(TreatmentRoom[]::new));
        JComboBox<BookingType> bookingType = new JComboBox<>(BookingType.values());
        Appointment appointment = existing == null ? null : existing.appointment();
        LocalTime defaultStart = LocalTime.of(9, 0);
        JTextField day = new JTextField(date.toString());
        JTextField start = new JTextField((appointment == null ? defaultStart
                : appointment.start().toLocalTime()).toString());
        JTextField end = new JTextField((appointment == null ? defaultStart.plusMinutes(30)
                : appointment.end().toLocalTime()).toString());
        JTextField reason = new JTextField(appointment == null ? "" : appointment.reason());
        if (existing != null) {
            patient.setSelectedItem(existing.patient());
            doctor.setSelectedItem(existing.doctor());
            room.setSelectedItem(existing.room());
            bookingType.setSelectedItem(appointment.type());
        } else {
            bookingType.addActionListener(event -> {
                if (bookingType.getSelectedItem() == BookingType.WALK_IN) {
                    LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
                    day.setText(now.toLocalDate().toString());
                    start.setText(now.toLocalTime().toString());
                    end.setText(now.plusMinutes(30).toLocalTime().toString());
                }
            });
        }
        JButton findDoctor = new JButton("Check availability");
        findDoctor.addActionListener(event -> attempt(() -> {
            LocalDate selectedDate = LocalDate.parse(day.getText().trim());
            List<Doctor> available = logic.availableDoctors(appointment == null ? null : appointment.id(),
                    ((Patient) patient.getSelectedItem()).id(), ((TreatmentRoom) room.getSelectedItem()).id(),
                    selectedDate.atTime(LocalTime.parse(start.getText().trim())),
                    selectedDate.atTime(LocalTime.parse(end.getText().trim())));
            if (available.isEmpty()) {
                throw new IllegalArgumentException("No doctors are available for this patient, room and time.");
            }
            Doctor selected = (Doctor) JOptionPane.showInputDialog(this, "Select an available doctor",
                    "Doctor availability", JOptionPane.PLAIN_MESSAGE, null, available.toArray(), available.get(0));
            if (selected != null) doctor.setSelectedItem(selected);
        }));
        JPanel form = form("Patient", patient, "Doctor", doctor, "Treatment room", room, "Type", bookingType,
                "Date (YYYY-MM-DD)", day, "Start (HH:mm)", start, "End (HH:mm)", end,
                "Doctor lookup", findDoctor, "Reason", reason);
        boolean saved = editDialog("Appointment details", form, () -> {
            LocalDate selectedDate = LocalDate.parse(day.getText().trim());
            logic.book(appointment == null ? null : appointment.id(),
                    ((Patient) patient.getSelectedItem()).id(), ((Doctor) doctor.getSelectedItem()).id(),
                    ((TreatmentRoom) room.getSelectedItem()).id(),
                    selectedDate.atTime(LocalTime.parse(start.getText().trim())),
                    selectedDate.atTime(LocalTime.parse(end.getText().trim())),
                    (BookingType) bookingType.getSelectedItem(), reason.getText());
        });
        return saved ? LocalDate.parse(day.getText().trim()) : null;
    }

    private boolean editDialog(String title, JPanel form, Action save) throws IOException {
        JDialog dialog = new JDialog(this, title, true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBackground(AppTheme.SURFACE);
        panel.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
        panel.add(heading(title, 21, AppTheme.INK), BorderLayout.NORTH);
        panel.add(form, BorderLayout.CENTER);
        JLabel feedback = feedbackLabel();
        var saveButton = AppTheme.button("Save", true);
        var cancel = AppTheme.button("Cancel", false);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(saveButton);
        JPanel footer = new JPanel(new BorderLayout(0, 9));
        footer.setOpaque(false);
        footer.add(feedback, BorderLayout.NORTH);
        footer.add(buttons, BorderLayout.SOUTH);
        panel.add(footer, BorderLayout.SOUTH);
        boolean[] saved = {false};
        saveButton.addActionListener(event -> {
            try {
                save.run();
                saved[0] = true;
                dialog.dispose();
            } catch (IOException | IllegalArgumentException | DateTimeParseException invalid) {
                feedback.setText(errorMessage(invalid));
                dialog.pack();
            }
        });
        cancel.addActionListener(event -> dialog.dispose());
        JRootPane root = dialog.getRootPane();
        root.setDefaultButton(saveButton);
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "cancel");
        root.getActionMap().put("cancel", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { dialog.dispose(); }
        });
        dialog.setContentPane(panel);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        return saved[0];
    }

    private static int selectedRow(JTable table) {
        if (table.getSelectedRow() < 0) throw new IllegalArgumentException("Select a row first.");
        return table.convertRowIndexToModel(table.getSelectedRow());
    }

    private static JTable table(String... columns) {
        JTable table = new JTable(new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        });
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        AppTheme.styleTable(table);
        return table;
    }

    private static JPanel listing(JPanel actions, JTable table) {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(AppTheme.CANVAS);
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        actions.setOpaque(false);
        panel.add(actions, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(AppTheme.LINE));
        scroll.getViewport().setBackground(AppTheme.SURFACE);
        scroll.setColumnHeaderView(table.getTableHeader());
        panel.add(scroll, BorderLayout.CENTER);
        JLabel records = heading("", 12, AppTheme.MUTED);
        Runnable updateCount = () -> {
            int rows = table.getRowCount();
            records.setText(rows == 0 ? "No records to display" : rows + (rows == 1 ? " record" : " records"));
        };
        table.getModel().addTableModelListener(event -> updateCount.run());
        updateCount.run();
        panel.add(records, BorderLayout.SOUTH);
        return panel;
    }

    private static JLabel heading(String text, int size, Color color) {
        JLabel heading = new JLabel(text);
        heading.setForeground(color);
        heading.setFont(AppTheme.BODY.deriveFont(Font.BOLD, (float) size));
        return heading;
    }

    private static void refreshWhenShown(JPanel panel, Runnable refresh) {
        panel.addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                refresh.run();
            }
        });
    }

    private static JPanel form(Object... fields) {
        JPanel panel = new JPanel(new GridLayout(0, 2, 12, 8));
        panel.setOpaque(false);
        for (int index = 0; index < fields.length; index += 2) {
            JLabel label = new JLabel((String) fields[index]);
            JComponent input = (JComponent) fields[index + 1];
            label.setLabelFor(input);
            panel.add(label);
            panel.add(input);
        }
        return panel;
    }

    private static JPanel stackControls(JPanel filters, JPanel actions) {
        JPanel controls = new JPanel(new BorderLayout());
        filters.setOpaque(false);
        actions.setOpaque(false);
        controls.add(filters, BorderLayout.NORTH);
        if (actions.getComponentCount() > 0) controls.add(actions, BorderLayout.SOUTH);
        return controls;
    }

    private static void liveSearch(JTextField input, Runnable refresh) {
        Timer typing = new Timer(140, event -> {
            if (input.isShowing()) refresh.run();
        });
        typing.setRepeats(false);
        input.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent event) { typing.restart(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent event) { typing.restart(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent event) { typing.restart(); }
        });
        input.addActionListener(event -> {
            typing.stop();
            refresh.run();
        });
    }

    private void display(JPanel panel) {
        setContentPane(panel);
        revalidate();
        repaint();
    }

    private JButton addButton(JPanel panel, String label, Action action) {
        boolean primary = label.startsWith("Add") || label.startsWith("Register")
                || label.startsWith("Issue") || label.startsWith("Book") || label.equals("Generate")
                || label.equals("Record treatment") || label.equals("Dispense prescription");
        JButton button = AppTheme.button(label, primary);
        button.addActionListener(event -> attempt(action));
        panel.add(button);
        return button;
    }

    private static void bindSelection(JTable table, JButton button) {
        bindSelection(table, button, () -> true);
    }

    private static void bindSelection(JTable table, JButton button, BooleanSupplier eligible) {
        Runnable update = () -> button.setEnabled(table.getSelectedRow() >= 0
                && table.getRowCount() > 0 && eligible.getAsBoolean());
        update.run();
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) update.run();
        });
    }

    private static JLabel feedbackLabel() {
        return heading(" ", 13, new Color(151, 52, 57));
    }

    private void attempt(Action action) {
        try {
            action.run();
        } catch (IOException | IllegalArgumentException | DateTimeParseException error) {
            showError(error);
        }
    }

    private void showError(Exception error) {
        JOptionPane.showMessageDialog(this, errorMessage(error), "DomainCare", JOptionPane.ERROR_MESSAGE);
    }

    private static String errorMessage(Exception error) {
        return error instanceof DateTimeParseException
                ? "Enter the date or time in the format shown." : error.getMessage();
    }

    @FunctionalInterface
    private interface Action { void run() throws IOException; }

    @FunctionalInterface
    private interface RecordAction<T> { void run(T record) throws IOException; }
}
