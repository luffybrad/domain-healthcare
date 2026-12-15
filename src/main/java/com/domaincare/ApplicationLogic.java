package com.domaincare;

import com.domaincare.model.Appointment;
import com.domaincare.model.Appointment.BookingType;
import com.domaincare.model.Appointment.Status;
import com.domaincare.model.DoctorSchedule;
import com.domaincare.model.DoctorSlot;
import com.domaincare.model.Invoice;
import com.domaincare.model.Medicine;
import com.domaincare.model.Patient;
import com.domaincare.model.Person;
import com.domaincare.model.Prescription;
import com.domaincare.model.Staff;
import com.domaincare.model.Treatment;
import com.domaincare.model.TreatmentRoom;
import com.domaincare.persistence.ObjectStore;
import com.domaincare.persistence.StaffPassword;
import java.io.IOException;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/** Owns permissions, scheduling rules, and durable changes for one workstation. */
public final class ApplicationLogic {
    public enum Role { RECEPTIONIST, DOCTOR, PHARMACIST, ADMINISTRATOR }

    public static final class Doctor extends Person implements Serializable {
        private static final long serialVersionUID = 1L;
        private final int id;
        private final String name;
        private final String department;
        private final String specialty;

        public Doctor(int id, String name, String department, String specialty) {
            this.id = id;
            this.name = name;
            this.department = department;
            this.specialty = specialty;
        }

        @Override public int id() { return id; }
        @Override public String name() { return name; }
        public String department() { return department; }
        public String specialty() { return specialty; }
        @Override public String toString() { return name + " · " + department; }
    }

    public record ScheduleEntry(Appointment appointment, Patient patient,
            Doctor doctor, TreatmentRoom room) {}

    public record PharmacyEntry(int appointmentId, String patient, String doctor,
            Prescription prescription) {}

    public record CheckoutEntry(int appointmentId, int patientId, String patientName,
            LocalDateTime start, Status status) {
        @Override
        public String toString() {
            return "#" + appointmentId + " · " + patientName + " · " + start + " · "
                    + status.toString().replace('_', ' ');
        }
    }

    public record AppointmentReportRow(int id, LocalDateTime start, String doctor, String department,
            String room, BookingType bookingType, Status status) {}

    public record RevenueRow(LocalDate date, BigDecimal invoiced, BigDecimal received) {
        RevenueRow add(RevenueRow other) {
            return new RevenueRow(date, invoiced.add(other.invoiced), received.add(other.received));
        }
    }

    private record StaffAccount(Staff staff, StaffPassword password) implements Serializable {}
    private record StoredPrescription(int appointmentId, Prescription prescription) implements Serializable {}

    private static final Set<String> RECORD_TYPES = Set.of("patients", "appointments", "treatments",
            "prescriptions", "medicines", "invoices", "staff", "doctors", "rooms", "doctor-slots");

    private static final List<Doctor> DOCTORS = List.of(
            new Doctor(1, "Dr. Taylor", "General Medicine", "General practice"),
            new Doctor(2, "Dr. Morgan", "General Medicine", "General practice"),
            new Doctor(3, "Dr. Ellis", "Paediatrics", "Paediatrics"));
    private static final List<TreatmentRoom> ROOMS = List.of(
            new TreatmentRoom(1, "Room 101", TreatmentRoom.Status.ACTIVE, false),
            new TreatmentRoom(2, "Room 102", TreatmentRoom.Status.ACTIVE, false));
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2);

    private static final class DemoAccounts {
        private static final List<StaffAccount> ACCOUNTS = List.of(
                demoAccount(1001, "System Administrator", "admin", Role.ADMINISTRATOR, null),
                demoAccount(1002, "Demo Receptionist", "reception", Role.RECEPTIONIST, null),
                demoAccount(1003, "Demo Pharmacist", "pharmacy", Role.PHARMACIST, null),
                demoAccount(1004, "Dr. Taylor", "doctor", Role.DOCTOR, 1));

        private static StaffAccount demoAccount(int id, String name, String username, Role role, Integer doctorId) {
            return new StaffAccount(new Staff(id, name, username, role, doctorId),
                    StaffPassword.create("DomainCareDemo".toCharArray()));
        }
    }

    private record Snapshot(ArrayList<Patient> patients, ArrayList<Appointment> appointments,
            ArrayList<Treatment> treatments, ArrayList<Medicine> medicines,
            ArrayList<Invoice> invoices, ArrayList<StaffAccount> accounts, ArrayList<Doctor> doctors,
            ArrayList<TreatmentRoom> rooms, ArrayList<DoctorSlot> slots,
            ArrayList<StoredPrescription> prescriptions) implements Serializable {
        Snapshot {
            // Reception-only snapshots deserialize the new fields as null.
            if (treatments == null) treatments = new ArrayList<>();
            if (medicines == null) medicines = new ArrayList<>(List.of(
                    new Medicine(1, "Demo medicine A", 40, new BigDecimal("5.00")),
                    new Medicine(2, "Demo medicine B", 25, new BigDecimal("8.00")),
                    new Medicine(3, "Demo medicine C", 10, new BigDecimal("12.00"))));
            if (invoices == null) invoices = new ArrayList<>();
            if (accounts == null) accounts = new ArrayList<>(DemoAccounts.ACCOUNTS);
            if (doctors == null) doctors = new ArrayList<>(DOCTORS);
            if (rooms == null) rooms = new ArrayList<>(ROOMS);
            if (slots == null) slots = new ArrayList<>();
            if (prescriptions == null) {
                prescriptions = new ArrayList<>();
                for (Treatment treatment : treatments) {
                    if (treatment.prescription() == null) continue;
                    Prescription old = treatment.prescription();
                    prescriptions.add(new StoredPrescription(treatment.appointmentId(),
                            new Prescription(old.items(), old.dispensedAt(), treatment.completedAt(), old.instructions())));
                }
                treatments.replaceAll(treatment -> new Treatment(treatment.appointmentId(), treatment.diagnosis(),
                        treatment.notes(), treatment.completedAt(), null));
            }
        }

        Snapshot copy() {
            return new Snapshot(new ArrayList<>(patients), new ArrayList<>(appointments),
                    new ArrayList<>(treatments), new ArrayList<>(medicines), new ArrayList<>(invoices),
                    new ArrayList<>(accounts), new ArrayList<>(doctors),
                    new ArrayList<>(rooms), new ArrayList<>(slots), new ArrayList<>(prescriptions));
        }
    }

    private final ObjectStore store;
    private Snapshot data;
    private boolean hasSavedData;
    private Role role;
    private int signedInDoctor;
    private int signedInStaff;

    public ApplicationLogic(ObjectStore store) throws IOException {
        this.store = store;
        Map<String, Object> records = store.readRecords(RECORD_TYPES);
        if (records.isEmpty()) {
            data = store.read(Snapshot.class, null);
            hasSavedData = data != null;
            if (data == null) {
                data = new Snapshot(new ArrayList<>(), new ArrayList<>(), null, null, null, null, null, null, null, null);
            }
        } else {
            hasSavedData = true;
            data = new Snapshot(readList(records, "patients", Patient.class),
                    readList(records, "appointments", Appointment.class), readList(records, "treatments", Treatment.class),
                    readList(records, "medicines", Medicine.class), readList(records, "invoices", Invoice.class),
                    readList(records, "staff", StaffAccount.class), readList(records, "doctors", Doctor.class),
                    readList(records, "rooms", TreatmentRoom.class), readList(records, "doctor-slots", DoctorSlot.class),
                    readList(records, "prescriptions", StoredPrescription.class));
        }
    }

    /** Populates a new store with fictional records for each role's workflow. */
    boolean seedDemoData(LocalDate today) throws IOException {
        if (hasSavedData || !store.readRecords(Set.of("patients")).isEmpty()
                || store.read(Snapshot.class, null) != null) return false;
        LocalDate yesterday = today.minusDays(1);
        var patients = List.of(
                demoPatient(1, "Avery Quinn", 1989, "avery.quinn"),
                demoPatient(2, "Rowan Ellis", 1995, "rowan.ellis"),
                demoPatient(3, "Sasha Reed", 1978, "sasha.reed"),
                demoPatient(4, "Jordan Vega", 1984, "jordan.vega"),
                demoPatient(5, "Morgan Chen", 1992, "morgan.chen"),
                demoPatient(6, "Casey Brooks", 2001, "casey.brooks"));
        var appointments = List.of(
                demoAppointment(3001, 1, 1, 1, today.atTime(9, 0), BookingType.PHONE, Status.CHECKED_IN, "Follow-up visit"),
                demoAppointment(3002, 2, 1, 1, today.atTime(10, 0), BookingType.PHONE, Status.CONFIRMED, "Routine check-up"),
                demoAppointment(3003, 3, 2, 2, today.atTime(11, 0), BookingType.WALK_IN, Status.BOOKED, "Walk-in consultation"),
                demoAppointment(3004, 4, 2, 2, today.atTime(14, 0), BookingType.PHONE, Status.CANCELLED, "Scheduled review"),
                demoAppointment(3005, 5, 1, 1, yesterday.atTime(9, 0), BookingType.PHONE, Status.COMPLETED, "Follow-up visit"),
                demoAppointment(3006, 6, 1, 1, yesterday.atTime(10, 0), BookingType.PHONE, Status.COMPLETED, "Routine review"),
                demoAppointment(3007, 5, 1, 1, yesterday.minusDays(1).atTime(9, 0), BookingType.PHONE, Status.NO_SHOW, "Scheduled review"),
                demoAppointment(3008, 3, 2, 2, yesterday.atTime(14, 0), BookingType.PHONE, Status.NO_SHOW, "Follow-up visit"),
                demoAppointment(3009, 4, 2, 2, yesterday.atTime(15, 0), BookingType.PHONE, Status.COMPLETED, "Routine review"));
        commit(next -> {
            next.patients.addAll(patients);
            next.appointments.addAll(appointments);
            next.treatments.addAll(List.of(
                    demoTreatment(3005, yesterday.atTime(9, 30)),
                    demoTreatment(3006, yesterday.atTime(10, 30)),
                    demoTreatment(3009, yesterday.atTime(15, 30))));
            next.prescriptions.addAll(List.of(
                    new StoredPrescription(3005, new Prescription(List.of(
                            new Prescription.Item(1, "Fictional label directions", 2, "Demo dose", "Demo duration"),
                            new Prescription.Item(2, "Fictional label directions", 3, "Demo dose", "Demo duration")),
                            null, yesterday.atTime(9, 30), "Demonstration only")),
                    new StoredPrescription(3006, new Prescription(List.of(
                            new Prescription.Item(3, "Fictional label directions", 1, "Demo dose", "Demo duration")),
                            yesterday.atTime(10, 45), yesterday.atTime(10, 30), "Demonstration only"))));
            next.medicines.set(2, new Medicine(3, next.medicines.get(2).name(),
                    next.medicines.get(2).stock() - 1, next.medicines.get(2).unitPrice()));
            next.invoices.addAll(List.of(
                    demoInvoice(1001, 3005, 3007, patients.get(4), today.atTime(8, 0), "1200.00", "50.00", "1000.00"),
                    demoInvoice(1002, 3006, null, patients.get(5), today.atTime(8, 15), "500.00", "0.00", "500.00"),
                    demoInvoice(1003, 3009, null, patients.get(3), today.atTime(8, 30), "650.00", "0.00", null)));
            next.slots.add(new DoctorSlot(1, 2, today, LocalTime.of(12, 0), LocalTime.of(13, 0), false));
            next.rooms.add(new TreatmentRoom(3, "Room 103", TreatmentRoom.Status.MAINTENANCE, true));
        });
        return true;
    }

    private static Patient demoPatient(int id, String name, int year, String email) {
        return new Patient(id, name, LocalDate.of(year, id, 12), "", id + " Example Lane",
                "PAT-" + (1000 + id), email + "@example.test");
    }

    private static Appointment demoAppointment(int id, int patientId, int doctorId, int roomId,
            LocalDateTime start, BookingType type, Status status, String reason) {
        return new Appointment(id, patientId, doctorId, roomId, start, start.plusMinutes(30), type, status, reason);
    }

    private static Treatment demoTreatment(int appointmentId, LocalDateTime date) {
        return new Treatment(appointmentId, "Fictional demo finding", "Sample consultation notes.", date, null);
    }

    private static Invoice demoInvoice(int id, int appointmentId, Integer noShow, Patient patient,
            LocalDateTime issued, String fee, String penalty, String payment) {
        List<Invoice.Payment> payments = payment == null ? List.of()
                : List.of(new Invoice.Payment(issued, new BigDecimal(payment)));
        return new Invoice(id, appointmentId, noShow, patient.name(), patient.address(), issued,
                new BigDecimal(fee), new BigDecimal(penalty), payments);
    }

    private static <T> ArrayList<T> readList(Map<String, Object> records, String name, Class<T> type)
            throws IOException {
        if (!(records.get(name) instanceof List<?> list)) throw new IOException("Invalid " + name + " records.");
        ArrayList<T> parsed = new ArrayList<>();
        for (Object record : list) {
            if (!type.isInstance(record)) throw new IOException("Invalid entry in " + name + " records.");
            parsed.add(type.cast(record));
        }
        return parsed;
    }

    public Role login(String username, char[] password) {
        logout();
        String normalized = normalizeUsername(username);
        StaffAccount account = data.accounts.stream().filter(item -> item.staff.username().equals(normalized))
                .findFirst().orElse(null);
        if (account == null || !account.password.matches(password)) {
            throw new IllegalArgumentException("Incorrect username or password.");
        }
        Staff staff = account.staff;
        signedInStaff = staff.id();
        role = staff.role();
        signedInDoctor = role == Role.DOCTOR ? staff.doctorId() : 0;
        return role;
    }

    public void logout() {
        role = null;
        signedInDoctor = 0;
        signedInStaff = 0;
    }

    public String signedInName() {
        if (role == null) throw new IllegalArgumentException("Sign in to continue.");
        return data.accounts.stream().filter(account -> account.staff.id() == signedInStaff)
                .findFirst().orElseThrow().staff.name();
    }

    public List<Staff> staff() {
        require(Role.ADMINISTRATOR);
        return data.accounts.stream().map(StaffAccount::staff).toList();
    }

    public void saveStaff(Integer id, String name, String username, Role assignedRole, Integer doctorId,
            char[] password) throws IOException {
        require(Role.ADMINISTRATOR);
        String normalized = normalizeUsername(username);
        if (name.isBlank() || !normalized.matches("[a-z0-9._-]{1,40}") || assignedRole == null) {
            throw new IllegalArgumentException("Enter a name, role, and a username of up to 40 letters, digits, dots, underscores, or hyphens.");
        }
        StaffAccount current = id == null ? null : data.accounts.stream()
                .filter(account -> account.staff.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select an existing staff record."));
        if (id != null && id == signedInStaff && assignedRole != Role.ADMINISTRATOR) {
            throw new IllegalArgumentException("You cannot change your own administrator role.");
        }
        if (data.accounts.stream().anyMatch(account -> account != current
                && account.staff.username().equals(normalized))) {
            throw new IllegalArgumentException("This username is already in use.");
        }
        if (assignedRole == Role.DOCTOR) {
            if (doctorId == null) throw new IllegalArgumentException("Select a doctor for this account.");
            doctor(doctorId);
            if (data.accounts.stream().anyMatch(account -> account != current
                    && doctorId.equals(account.staff.doctorId()))) {
                throw new IllegalArgumentException("This doctor already has a staff account.");
            }
        }
        boolean keepPassword = current != null && password.length == 0;
        if (!keepPassword && (password.length < 8 || password.length > 128)) {
            throw new IllegalArgumentException("Enter a password between 8 and 128 characters.");
        }
        int staffId = id == null ? data.accounts.stream().mapToInt(account -> account.staff.id()).max()
                .orElse(1000) + 1 : id;
        Staff staff = new Staff(staffId, name.trim(), normalized, assignedRole,
                assignedRole == Role.DOCTOR ? doctorId : null);
        StaffAccount updated = new StaffAccount(staff,
                keepPassword ? current.password : StaffPassword.create(password));
        commit(next -> {
            if (current == null) next.accounts.add(updated);
            else next.accounts.set(next.accounts.indexOf(current), updated);
        });
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    public List<AppointmentReportRow> appointmentReport(LocalDate from, LocalDate through, boolean noShowsOnly) {
        require(Role.ADMINISTRATOR);
        validateReportDates(from, through);
        return data.appointments.stream()
                .filter(appointment -> inReportPeriod(appointment.start(), from, through))
                .filter(appointment -> !noShowsOnly || appointment.status() == Status.NO_SHOW)
                .sorted(Comparator.comparing(Appointment::start).thenComparingInt(Appointment::id))
                .map(appointment -> {
                    Doctor doctor = doctor(appointment.doctorId());
                    return new AppointmentReportRow(appointment.id(), appointment.start(), doctor.name(),
                            doctor.department(), room(appointment.roomId()).name(),
                            appointment.type(), appointment.status());
                }).toList();
    }

    public List<RevenueRow> revenueReport(LocalDate from, LocalDate through) {
        require(Role.ADMINISTRATOR);
        validateReportDates(from, through);
        Map<LocalDate, RevenueRow> daily = new TreeMap<>();
        for (Invoice invoice : data.invoices) {
            if (inReportPeriod(invoice.issuedAt(), from, through)) {
                LocalDate date = invoice.issuedAt().toLocalDate();
                daily.merge(date, new RevenueRow(date, invoice.total(), ZERO_MONEY), RevenueRow::add);
            }
            for (Invoice.Payment payment : invoice.payments()) {
                if (inReportPeriod(payment.receivedAt(), from, through)) {
                    LocalDate date = payment.receivedAt().toLocalDate();
                    daily.merge(date, new RevenueRow(date, ZERO_MONEY, payment.amount()), RevenueRow::add);
                }
            }
        }
        return List.copyOf(daily.values());
    }

    private static void validateReportDates(LocalDate from, LocalDate through) {
        if (from.isAfter(through)) throw new IllegalArgumentException("The end date must be on or after the start date.");
    }

    private static boolean inReportPeriod(LocalDateTime time, LocalDate from, LocalDate through) {
        LocalDate date = time.toLocalDate();
        return !date.isBefore(from) && !date.isAfter(through);
    }

    public List<Patient> patients(String query) {
        require(Role.RECEPTIONIST);
        String term = query.trim().toLowerCase(Locale.ROOT);
        return data.patients.stream().filter(patient ->
                patient.name().toLowerCase(Locale.ROOT).contains(term)
                || patient.phone().contains(term) || Integer.toString(patient.id()).equals(term)
                || patient.patientNumber().toLowerCase(Locale.ROOT).contains(term)
                || patient.email().toLowerCase(Locale.ROOT).contains(term))
                .sorted(Comparator.comparing(Patient::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    public void savePatient(Integer id, String name, LocalDate birthDate, String phone,
            String address) throws IOException {
        require(Role.RECEPTIONIST);
        Patient existing = id == null ? null : patient(id);
        savePatient(id, name, birthDate, phone, address,
                existing == null ? "" : existing.patientNumber(), existing == null ? "" : existing.email());
    }

    public void savePatient(Integer id, String name, LocalDate birthDate, String phone,
            String address, String patientNumber, String email) throws IOException {
        require(Role.RECEPTIONIST);
        if (name.isBlank() || birthDate == null || birthDate.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Enter a name and a valid date of birth.");
        }
        if (id != null) patient(id);
        int patientId = id == null
                ? data.patients.stream().mapToInt(Patient::id).max().orElse(0) + 1 : id;
        String number = patientNumber.isBlank() ? "PAT" + patientId : patientNumber.trim();
        if (data.patients.stream().anyMatch(item -> item.id() != patientId
                && item.patientNumber().equalsIgnoreCase(number))) {
            throw new IllegalArgumentException("This patient number is already in use.");
        }
        if (!email.isBlank() && !email.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException("Enter a valid email address or leave it blank.");
        }
        commit(next -> {
            next.patients.removeIf(existing -> existing.id() == patientId);
            next.patients.add(new Patient(patientId, name.trim(), birthDate,
                    phone.trim(), address.trim(), number, email.trim()));
        });
    }

    public List<Doctor> doctors() {
        require(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        return List.copyOf(data.doctors);
    }

    public List<TreatmentRoom> rooms() {
        require(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        return List.copyOf(data.rooms);
    }

    public List<DoctorSlot> doctorSlots() {
        require(Role.ADMINISTRATOR, Role.RECEPTIONIST);
        return data.slots.stream().sorted(Comparator.comparing(DoctorSlot::date)
                .thenComparing(DoctorSlot::start)).toList();
    }

    public void saveDoctor(Integer id, String name, String department, String specialty) throws IOException {
        require(Role.ADMINISTRATOR);
        if (name.isBlank() || department.isBlank() || specialty.isBlank()) {
            throw new IllegalArgumentException("Enter the doctor's name, department and specialty.");
        }
        int key = recordId(data.doctors, id, Doctor::id);
        Doctor doctor = new Doctor(key, name.trim(), department.trim(), specialty.trim());
        commit(next -> saveRecord(next.doctors, key, Doctor::id, doctor));
    }

    public void saveRoom(Integer id, String name, TreatmentRoom.Status status, boolean available) throws IOException {
        require(Role.ADMINISTRATOR);
        if (name.isBlank() || status == null) throw new IllegalArgumentException("Enter a room name and status.");
        int key = recordId(data.rooms, id, TreatmentRoom::id);
        if (data.rooms.stream().anyMatch(room -> room.id() != key && room.name().equalsIgnoreCase(name.trim()))) {
            throw new IllegalArgumentException("This room name is already in use.");
        }
        TreatmentRoom room = new TreatmentRoom(key, name.trim(), status, !available);
        if (!room.available() && pendingAppointments().stream().anyMatch(item -> item.roomId() == key)) {
            throw new IllegalArgumentException("This room has active bookings. Reschedule or cancel them before closing it.");
        }
        commit(next -> saveRecord(next.rooms, key, TreatmentRoom::id, room));
    }

    public void saveDoctorSlot(Integer id, int doctorId, LocalDate date, LocalTime start,
            LocalTime end, boolean available) throws IOException {
        require(Role.ADMINISTRATOR, Role.RECEPTIONIST);
        doctor(doctorId);
        validateInterval(date.atTime(start), date.atTime(end));
        int key = recordId(data.slots, id, DoctorSlot::id);
        if (data.slots.stream().anyMatch(slot -> slot.id() != key && slot.doctorId() == doctorId
                && slot.date().equals(date) && slot.start().isBefore(end) && slot.end().isAfter(start))) {
            throw new IllegalArgumentException("This slot overlaps another availability entry for the doctor.");
        }
        DoctorSlot slot = new DoctorSlot(key, doctorId, date, start, end, available);
        commit(next -> {
            saveRecord(next.slots, key, DoctorSlot::id, slot);
            checkAvailabilityChange(next.slots);
        });
    }

    public void saveMedicine(Integer id, String name, int stock, BigDecimal unitPrice) throws IOException {
        require(Role.ADMINISTRATOR, Role.PHARMACIST);
        if (name.isBlank() || stock < 0) {
            throw new IllegalArgumentException("Enter a medicine name and a nonnegative stock quantity.");
        }
        int key = recordId(data.medicines, id, Medicine::id);
        Medicine medicine = new Medicine(key, name.trim(), stock, money(unitPrice));
        commit(next -> saveRecord(next.medicines, key, Medicine::id, medicine));
    }

    public void deleteDoctor(int id) throws IOException {
        require(Role.ADMINISTRATOR);
        if (data.appointments.stream().anyMatch(item -> item.doctorId() == id)
                || data.slots.stream().anyMatch(item -> item.doctorId() == id)
                || data.accounts.stream().anyMatch(item -> Integer.valueOf(id).equals(item.staff.doctorId()))) {
            throw new IllegalArgumentException("This doctor is linked to appointments, availability or a staff account.");
        }
        commit(next -> next.doctors.removeIf(item -> item.id() == id));
    }

    public void deleteDoctorSlot(int id) throws IOException {
        require(Role.ADMINISTRATOR, Role.RECEPTIONIST);
        commit(next -> {
            next.slots.removeIf(item -> item.id() == id);
            checkAvailabilityChange(next.slots);
        });
    }

    public void deleteRoom(int id) throws IOException {
        require(Role.ADMINISTRATOR);
        if (data.appointments.stream().anyMatch(item -> item.roomId() == id)) {
            throw new IllegalArgumentException("This room has appointment records. Change its availability instead.");
        }
        commit(next -> next.rooms.removeIf(item -> item.id() == id));
    }

    public void deleteMedicine(int id) throws IOException {
        require(Role.ADMINISTRATOR, Role.PHARMACIST);
        if (data.prescriptions.stream().map(StoredPrescription::prescription)
                .flatMap(prescription -> prescription.items().stream()).anyMatch(item -> item.medicineId() == id)) {
            throw new IllegalArgumentException("This medicine is already linked to a prescription.");
        }
        commit(next -> next.medicines.removeIf(item -> item.id() == id));
    }

    public void deletePatient(int id) throws IOException {
        require(Role.RECEPTIONIST);
        if (data.appointments.stream().anyMatch(item -> item.patientId() == id)) {
            throw new IllegalArgumentException("This patient has appointment records.");
        }
        commit(next -> next.patients.removeIf(item -> item.id() == id));
    }

    public void deleteStaff(int id) throws IOException {
        require(Role.ADMINISTRATOR);
        if (id == signedInStaff) throw new IllegalArgumentException("You cannot delete your own account.");
        commit(next -> next.accounts.removeIf(item -> item.staff.id() == id));
    }

    private static <T> int recordId(List<T> records, Integer id, ToIntFunction<T> key) {
        if (id == null) return records.stream().mapToInt(key).max().orElse(0) + 1;
        if (records.stream().noneMatch(record -> key.applyAsInt(record) == id)) {
            throw new IllegalArgumentException("Select an existing record.");
        }
        return id;
    }

    private static <T> void saveRecord(ArrayList<T> records, int id, ToIntFunction<T> key, T updated) {
        records.removeIf(record -> key.applyAsInt(record) == id);
        records.add(updated);
    }

    public List<Doctor> availableDoctors(Integer appointmentId, int patientId, int roomId,
            LocalDateTime start, LocalDateTime end) {
        require(Role.RECEPTIONIST);
        validateInterval(start, end);
        if (!room(roomId).available()) return List.of();
        return data.doctors.stream().filter(doctor -> worksDuring(doctor.id(), start, end))
                .filter(doctor -> !hasConflict(appointmentId, patientId, doctor.id(), roomId, start, end))
                .toList();
    }

    public List<ScheduleEntry> schedule(LocalDate date, boolean includeClosed) {
        require(Role.RECEPTIONIST, Role.DOCTOR);
        return data.appointments.stream()
                .filter(appointment -> appointment.start().toLocalDate().equals(date))
                .filter(appointment -> role != Role.DOCTOR || appointment.doctorId() == signedInDoctor)
                .filter(appointment -> includeClosed || occupiesSlot(appointment))
                .sorted(Comparator.comparing(Appointment::start))
                .map(appointment -> new ScheduleEntry(appointment, patient(appointment.patientId()),
                        doctor(appointment.doctorId()), room(appointment.roomId()))).toList();
    }

    public void book(Integer id, int patientId, int doctorId, int roomId, LocalDateTime start,
            LocalDateTime end, BookingType type) throws IOException {
        require(Role.RECEPTIONIST);
        book(id, patientId, doctorId, roomId, start, end, type, id == null ? "" : appointment(id).reason());
    }

    public void book(Integer id, int patientId, int doctorId, int roomId, LocalDateTime start,
            LocalDateTime end, BookingType type, String reason) throws IOException {
        require(Role.RECEPTIONIST);
        patient(patientId);
        doctor(doctorId);
        if (!room(roomId).available()) throw new IllegalArgumentException("Select an available treatment room.");
        Appointment existing = id == null ? null : appointment(id);
        if (existing != null && existing.status() != Status.BOOKED && existing.status() != Status.CONFIRMED) {
            throw new IllegalArgumentException("Only booked or confirmed appointments can be rescheduled.");
        }
        validateInterval(start, end);
        if (!worksDuring(doctorId, start, end)) {
            throw new IllegalArgumentException("The doctor is outside their working hours.");
        }
        if (hasConflict(id, patientId, doctorId, roomId, start, end)) {
            throw new IllegalArgumentException("The doctor, room or patient is already booked.");
        }
        int appointmentId = id == null
                ? data.appointments.stream().mapToInt(Appointment::id).max().orElse(3000) + 1 : id;
        replace(new Appointment(appointmentId, patientId, doctorId, roomId, start, end, type, Status.BOOKED,
                reason.trim()));
    }

    public List<Status> availableStatusChanges(int id) {
        require(Role.RECEPTIONIST, Role.DOCTOR);
        Appointment current = appointment(id);
        if (role == Role.DOCTOR) {
            requireAssignedDoctor(current);
            return current.status() == Status.CHECKED_IN && canAttend(current)
                    ? List.of(Status.IN_CONSULTATION) : List.of();
        }
        if (current.status() != Status.BOOKED && current.status() != Status.CONFIRMED) return List.of();
        var choices = new ArrayList<Status>();
        if ((current.status() == Status.CONFIRMED || current.type() == BookingType.WALK_IN)
                && canAttend(current)) choices.add(Status.CHECKED_IN);
        if (current.status() == Status.BOOKED) choices.add(Status.CONFIRMED);
        choices.add(Status.CANCELLED);
        if (current.status() == Status.CONFIRMED && !LocalDateTime.now().isBefore(current.end())) {
            choices.add(Status.NO_SHOW);
        }
        return List.copyOf(choices);
    }

    private boolean canAttend(Appointment appointment) {
        return !appointment.start().toLocalDate().isAfter(LocalDate.now())
                && room(appointment.roomId()).available()
                && worksDuring(appointment.doctorId(), appointment.start(), appointment.end());
    }

    public void changeStatus(int id, Status next) throws IOException {
        if (!availableStatusChanges(id).contains(next)) {
            throw new IllegalArgumentException("That status change is unavailable.");
        }
        Appointment current = appointment(id);
        replace(new Appointment(id, current.patientId(), current.doctorId(), current.roomId(),
                current.start(), current.end(), current.type(), next, current.reason()));
    }

    public List<Medicine> medicines() {
        require(Role.DOCTOR, Role.PHARMACIST, Role.ADMINISTRATOR);
        return List.copyOf(data.medicines);
    }

    public List<CheckoutEntry> checkoutAppointments() {
        require(Role.RECEPTIONIST);
        return data.appointments.stream()
                .filter(appointment -> appointment.status() == Status.COMPLETED
                        || appointment.status() == Status.NO_SHOW)
                .filter(appointment -> !alreadyInvoiced(appointment.id()))
                .sorted(Comparator.comparing(Appointment::start).reversed())
                .map(appointment -> new CheckoutEntry(appointment.id(), appointment.patientId(),
                        patient(appointment.patientId()).name(), appointment.start(), appointment.status()))
                .toList();
    }

    public List<Invoice> invoices() {
        require(Role.RECEPTIONIST);
        return List.copyOf(data.invoices);
    }

    public void issueInvoice(int appointmentId, Integer noShowId, BigDecimal medicalFee,
            BigDecimal penalty) throws IOException {
        require(Role.RECEPTIONIST);
        Appointment appointment = appointment(appointmentId);
        if (alreadyInvoiced(appointmentId)) {
            throw new IllegalArgumentException("This appointment has already been invoiced.");
        }
        BigDecimal fee = money(medicalFee);
        BigDecimal charge = money(penalty);
        if (appointment.status() == Status.NO_SHOW) {
            if (fee.signum() != 0 || noShowId != null) {
                throw new IllegalArgumentException("A standalone no-show invoice can only include its own penalty.");
            }
            noShowId = appointmentId;
        } else if (appointment.status() != Status.COMPLETED) {
            throw new IllegalArgumentException("Select a completed appointment or a recorded no-show.");
        } else if (fee.signum() == 0) {
            throw new IllegalArgumentException("Enter a positive medical fee for the completed appointment.");
        }
        if (noShowId == null && charge.signum() != 0) {
            throw new IllegalArgumentException("Select a recorded no-show to charge a penalty.");
        }
        if (noShowId != null) {
            Appointment missed = appointment(noShowId);
            if (missed.status() != Status.NO_SHOW || missed.patientId() != appointment.patientId()
                    || alreadyInvoiced(missed.id()) || charge.signum() == 0) {
                throw new IllegalArgumentException("Select an uninvoiced no-show for this patient and enter a positive penalty.");
            }
        }
        Patient addressee = patient(appointment.patientId());
        int id = data.invoices.stream().mapToInt(Invoice::id).max().orElse(1000) + 1;
        Invoice invoice = new Invoice(id, appointmentId, noShowId, addressee.name(),
                addressee.address(), LocalDateTime.now(), fee, charge, List.of());
        commit(next -> next.invoices.add(invoice));
    }

    public void recordPayment(int invoiceId, BigDecimal amount) throws IOException {
        require(Role.RECEPTIONIST);
        Invoice current = data.invoices.stream().filter(invoice -> invoice.id() == invoiceId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select an issued invoice."));
        BigDecimal payment = money(amount);
        if (payment.signum() == 0 || payment.compareTo(current.balance()) > 0) {
            throw new IllegalArgumentException("Enter a payment greater than zero and no more than the balance.");
        }
        List<Invoice.Payment> payments = new ArrayList<>(current.payments());
        payments.add(new Invoice.Payment(LocalDateTime.now(), payment));
        Invoice updated = new Invoice(current.id(), current.appointmentId(), current.noShowAppointmentId(),
                current.patientName(), current.mailingAddress(), current.issuedAt(), current.medicalFee(),
                current.penalty(), payments);
        commit(next -> next.invoices.set(next.invoices.indexOf(current), updated));
    }

    private boolean alreadyInvoiced(int id) {
        return data.invoices.stream().anyMatch(invoice ->
                invoice.appointmentId() == id || Integer.valueOf(id).equals(invoice.noShowAppointmentId()));
    }

    private static BigDecimal money(BigDecimal amount) {
        if (amount.signum() < 0 || amount.compareTo(new BigDecimal("999999999.99")) > 0) {
            throw new IllegalArgumentException("Enter a nonnegative amount up to 999999999.99.");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException invalid) {
            throw new IllegalArgumentException("Use no more than two decimal places.");
        }
    }

    public Treatment completedTreatment(int appointmentId) {
        require(Role.DOCTOR);
        requireAssignedDoctor(appointment(appointmentId));
        Treatment completed = treatment(appointmentId);
        return new Treatment(appointmentId, completed.diagnosis(), completed.notes(), completed.completedAt(),
                prescriptionFor(appointmentId));
    }

    public Prescription assignedPrescription(int appointmentId) {
        require(Role.DOCTOR);
        requireAssignedDoctor(appointment(appointmentId));
        return prescriptionFor(appointmentId);
    }

    public void issuePrescription(int appointmentId, List<Prescription.Item> items, String instructions)
            throws IOException {
        require(Role.DOCTOR);
        Appointment current = appointment(appointmentId);
        requireAssignedDoctor(current);
        if (current.status() != Status.IN_CONSULTATION && current.status() != Status.COMPLETED) {
            throw new IllegalArgumentException("Select a consultation in progress or a completed appointment.");
        }
        if (current.start().toLocalDate().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("A future appointment cannot be treated or prescribed for.");
        }
        Prescription prescription = newPrescription(appointmentId, items, instructions);
        commit(next -> next.prescriptions.add(new StoredPrescription(appointmentId, prescription)));
    }

    public void completeTreatment(int appointmentId, String diagnosis, String notes,
            List<Prescription.Item> items) throws IOException {
        completeTreatment(appointmentId, diagnosis, notes, items, "");
    }

    public void completeTreatment(int appointmentId, String diagnosis, String notes,
            List<Prescription.Item> items, String prescriptionInstructions) throws IOException {
        require(Role.DOCTOR);
        Appointment current = appointment(appointmentId);
        requireAssignedDoctor(current);
        if (current.status() != Status.IN_CONSULTATION) {
            throw new IllegalArgumentException("Start the consultation before completing treatment.");
        }
        if (current.start().toLocalDate().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("A future appointment cannot be completed.");
        }
        if (diagnosis.isBlank() || notes.isBlank()) {
            throw new IllegalArgumentException("Enter a diagnosis and treatment notes.");
        }
        LocalDateTime now = LocalDateTime.now();
        Prescription prescription = items.isEmpty() ? null
                : newPrescription(appointmentId, items, prescriptionInstructions);
        Treatment completed = new Treatment(appointmentId, diagnosis.trim(), notes.trim(), now, null);
        Appointment updated = new Appointment(appointmentId, current.patientId(), current.doctorId(),
                current.roomId(), current.start(), current.end(), current.type(), Status.COMPLETED, current.reason());
        commit(next -> {
            next.appointments.set(next.appointments.indexOf(current), updated);
            next.treatments.add(completed);
            if (prescription != null) next.prescriptions.add(new StoredPrescription(appointmentId, prescription));
        });
    }

    private Prescription newPrescription(int appointmentId, List<Prescription.Item> items, String instructions) {
        if (prescriptionFor(appointmentId) != null) {
            throw new IllegalArgumentException("This appointment already has a prescription.");
        }
        if (items.isEmpty()) throw new IllegalArgumentException("Add at least one prescribed medicine.");
        for (Prescription.Item item : items) {
            medicine(item.medicineId());
            if (item.quantity() <= 0 || item.instructions().isBlank()) {
                throw new IllegalArgumentException("Each prescribed medicine needs instructions and a positive quantity.");
            }
        }
        return new Prescription(items, null, LocalDateTime.now(), instructions.trim());
    }

    private Prescription prescriptionFor(int appointmentId) {
        return data.prescriptions.stream().filter(record -> record.appointmentId() == appointmentId)
                .map(StoredPrescription::prescription).findFirst().orElse(null);
    }

    public List<PharmacyEntry> prescriptions() {
        require(Role.PHARMACIST);
        return data.prescriptions.stream()
                .sorted(Comparator.comparing((StoredPrescription record) -> record.prescription().prescribedAt()).reversed())
                .map(record -> {
                    Appointment appointment = appointment(record.appointmentId());
                    return new PharmacyEntry(appointment.id(), patient(appointment.patientId()).name(),
                            doctor(appointment.doctorId()).name(), record.prescription());
                }).toList();
    }

    public void dispense(int appointmentId) throws IOException {
        require(Role.PHARMACIST);
        Prescription prescription = prescriptionFor(appointmentId);
        if (prescription == null || prescription.dispensedAt() != null) {
            throw new IllegalArgumentException("Select a pending prescription.");
        }
        Map<Integer, Long> quantities = new LinkedHashMap<>();
        for (Prescription.Item item : prescription.items()) {
            quantities.merge(item.medicineId(), (long) item.quantity(), Long::sum);
        }
        List<Medicine> updatedStock = new ArrayList<>();
        for (var line : quantities.entrySet()) {
            Medicine medicine = medicine(line.getKey());
            long requested = line.getValue();
            if (requested > medicine.stock()) {
                throw new IllegalArgumentException(medicine.name() + " has " + medicine.stock()
                        + " units available. The prescription requires " + requested + ".");
            }
            updatedStock.add(new Medicine(medicine.id(), medicine.name(), medicine.stock() - (int) requested,
                    medicine.unitPrice()));
        }
        var dispensed = new StoredPrescription(appointmentId, new Prescription(prescription.items(),
                LocalDateTime.now(), prescription.prescribedAt(), prescription.instructions()));
        commit(next -> {
            for (Medicine updated : updatedStock) {
                next.medicines.set(next.medicines.indexOf(medicine(updated.id())), updated);
            }
            next.prescriptions.removeIf(record -> record.appointmentId() == appointmentId);
            next.prescriptions.add(dispensed);
        });
    }

    private void requireAssignedDoctor(Appointment appointment) {
        if (appointment.doctorId() != signedInDoctor) {
            throw new IllegalArgumentException("This appointment is assigned to another doctor.");
        }
    }

    private Treatment treatment(int appointmentId) {
        return data.treatments.stream().filter(record -> record.appointmentId() == appointmentId)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("No completed treatment was found."));
    }

    private Medicine medicine(int id) {
        return data.medicines.stream().filter(record -> record.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select a medicine from the stock list."));
    }

    private void replace(Appointment appointment) throws IOException {
        commit(next -> {
            next.appointments.removeIf(existing -> existing.id() == appointment.id());
            next.appointments.add(appointment);
        });
    }

    private void commit(Consumer<Snapshot> edit) throws IOException {
        Snapshot next = data.copy();
        edit.accept(next);
        store.saveRecords(Map.of("patients", next.patients, "appointments", next.appointments,
                "treatments", next.treatments, "prescriptions", next.prescriptions, "medicines", next.medicines,
                "invoices", next.invoices, "staff", next.accounts, "doctors", next.doctors,
                "rooms", next.rooms, "doctor-slots", next.slots));
        data = next;
        hasSavedData = true;
    }

    private void require(Role... allowed) {
        if (role == null || !List.of(allowed).contains(role)) {
            throw new IllegalArgumentException("This operation is unavailable for your role.");
        }
    }

    private Patient patient(int id) {
        return data.patients.stream().filter(record -> record.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select an existing patient."));
    }

    private Appointment appointment(int id) {
        return data.appointments.stream().filter(record -> record.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select an existing appointment."));
    }

    private Doctor doctor(int id) {
        return data.doctors.stream().filter(record -> record.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select an existing doctor."));
    }

    private TreatmentRoom room(int id) {
        return data.rooms.stream().filter(record -> record.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Select an existing room."));
    }

    private static boolean occupiesSlot(Appointment appointment) {
        return appointment.status() != Status.CANCELLED && appointment.status() != Status.NO_SHOW;
    }

    private static void validateInterval(LocalDateTime start, LocalDateTime end) {
        if (!start.isBefore(end) || !start.toLocalDate().equals(end.toLocalDate())) {
            throw new IllegalArgumentException("Enter an end time after the start on the same date.");
        }
    }

    private boolean worksDuring(int doctorId, LocalDateTime start, LocalDateTime end) {
        return worksDuring(data.slots, doctorId, start, end);
    }

    private List<Appointment> pendingAppointments() {
        LocalDateTime now = LocalDateTime.now();
        return data.appointments.stream().filter(ApplicationLogic::occupiesSlot)
                .filter(item -> item.status() != Status.COMPLETED)
                .filter(item -> item.end().isAfter(now) || item.status() == Status.CHECKED_IN
                        || item.status() == Status.IN_CONSULTATION)
                .toList();
    }

    private void checkAvailabilityChange(List<DoctorSlot> proposed) {
        for (Appointment item : pendingAppointments()) {
            if (worksDuring(item.doctorId(), item.start(), item.end())
                    && !worksDuring(proposed, item.doctorId(), item.start(), item.end())) {
                throw new IllegalArgumentException("Appointment #" + item.id()
                        + " would lose doctor availability. Reschedule or cancel it before changing this slot.");
            }
        }
    }

    private static boolean worksDuring(List<DoctorSlot> slots, int doctorId, LocalDateTime start, LocalDateTime end) {
        var regularHours = new DoctorSchedule(doctorId, start.getDayOfWeek(), LocalTime.of(8, 0), LocalTime.of(18, 0));
        List<DoctorSlot> dated = slots.stream().filter(slot -> slot.doctorId() == doctorId
                && slot.date().equals(start.toLocalDate())).toList();
        if (dated.stream().anyMatch(slot -> !slot.available() && slot.start().isBefore(end.toLocalTime())
                && slot.end().isAfter(start.toLocalTime()))) return false;
        return regularHours.covers(start, end) || dated.stream().anyMatch(slot -> slot.available()
                && !start.toLocalTime().isBefore(slot.start()) && !end.toLocalTime().isAfter(slot.end()));
    }

    private boolean hasConflict(Integer id, int patientId, int doctorId, int roomId,
            LocalDateTime start, LocalDateTime end) {
        return data.appointments.stream().filter(ApplicationLogic::occupiesSlot)
                .filter(other -> id == null || other.id() != id)
                .anyMatch(other -> (other.doctorId() == doctorId || other.roomId() == roomId
                        || other.patientId() == patientId)
                        && other.start().isBefore(end) && other.end().isAfter(start));
    }
}
