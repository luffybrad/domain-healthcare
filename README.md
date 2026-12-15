# DomainCare Hospital Management

DomainCare is a single-workstation Java Swing application for reception, appointments, treatment, pharmacy, checkout, and administration. It runs locally on Windows, macOS, or Linux with a graphical desktop.

## Clone and set up

You need access to the private GitHub repository, Git, and a JDK. Install **JDK 21** if you plan to use NetBeans 32. The project compiles to Java 17, so **JDK 17 or newer** works for the command-line build. On Linux, use a full JDK with desktop support. Install Apache Maven if you plan to build from a terminal.

Authenticate to GitHub using an account with repository access, then run:

```sh
git clone https://github.com/luffybrad/domain-healthcare.git
cd domain-healthcare
```

### Run in Apache NetBeans

1. Open **File → Open Project** and select the cloned folder containing `pom.xml`.
2. Right-click **domaincare-hms** and select **Run**. The project includes the NetBeans action that starts `com.domaincare.Main`. Maven downloads build dependencies on the first run.
3. To run the workflow tests, right-click the project and select **Test**.

### Build and run from a terminal

Run these commands from the repository root. They work in PowerShell, Command Prompt, and typical macOS or Linux shells.

```sh
java -version
mvn -version
mvn verify
java -jar target/domaincare-hms-1.0.0-SNAPSHOT.jar
```

`mvn verify` runs the JUnit tests and creates the runnable JAR. If Maven reports the wrong Java version, set `JAVA_HOME` to the installed JDK and reopen your terminal.

## Demo

Each initial demo account uses `DomainCareDemo` as its password.

| Username | Workspace |
| --- | --- |
| `reception` | Patients, booking, schedules, and checkout |
| `doctor` | Assigned appointments, treatment, and prescriptions |
| `pharmacy` | Prescriptions, dispensing, and medicine stock |
| `admin` | Staff, reference data, and reports |

On first use of a new data directory, DomainCare creates fictional patients, appointments, treatments, prescriptions, and invoices. Existing stores are kept as they are. The demo starts with appointment **3001** checked in for Dr. Taylor, a pending prescription for **3005**, and invoice **INV1001** with **250.00** outstanding. A cancelled appointment and two no-shows are also included. Sample dates are relative to when the data is first created. Use the appointment date filter if you return to the demo on a later day.

Use the username `reception` and password `DomainCareDemo`. Search the patient list as you type, select a patient, and choose **Book for patient**. You can also book from **Appointments**. Use **Previous day**, **Today**, or **Next day** to navigate the schedule. Select a booking and choose **Change status**. Confirm phone bookings before checking in the patient. Walk-ins can check in directly. Check-in becomes available on the scheduled day, and a confirmed appointment can become a no-show only after its scheduled end. Sign in as `doctor` to see Dr. Taylor's assigned appointments.

As `doctor`, select the checked-in appointment and choose **Start consultation**, then **Record treatment**. Enter the diagnosis and notes. Add medicine items with directions, quantity, dosage, and duration if needed, then save. Sign in as `pharmacy` with the same demo password to review the prescription and current stock, then dispense. Dispensing records the time and deducts the full prescription in one save only when all items are available.

The **Prescription** action can issue the prescription separately during the consultation, before treatment notes are saved, or after treatment is completed. The prescription stays associated with the appointment throughout.

As `reception`, open **Checkout** and issue an invoice for a completed appointment. Enter the medical fee. To add a penalty, select an uninvoiced no-show for the same patient and enter the penalty amount. You can also invoice a recorded no-show on its own. Fees and penalties are entered by reception because the design gives example amounts and leaves the rate rules open. Use **View or print invoice** for a copy, then **Record payment** as payments arrive. The invoice shows the remaining balance and payment status.

As `admin` with the same initial demo password, use **Staff** to view accounts or add and edit staff. New accounts can sign in with their assigned username and password. Select a doctor assignment for a doctor account. Leave the password field blank when editing to keep the existing password.

Use **Doctors**, **Doctor availability**, **Treatment rooms**, and **Medicines** to maintain the records used by booking and dispensing. On **Doctors**, select a record and choose **Manage sign-in** to create or update its linked staff account. Reception can also maintain dated doctor availability. An unavailable slot blocks an overlapping booking. An available slot can extend the regular 08:00–18:00 hours. Room status and availability both affect booking. Pharmacy can add, edit and restock medicines with a unit price.

Use **Reports** to generate and print appointments, no-shows, or revenue for an inclusive date range. Appointment reports use the scheduled date. Revenue shows invoiced amounts on the date of issue and actual payments on the date received, including partial payments. The **Medicines** report lists the current medicine IDs, names, stock quantities, and prices.

## Local data

The app saves separate serialized `.obj` files under `data/` in its working directory. A fresh clone seeds fictional demo records on first launch. Back up the entire data directory together, including its `current-records` index. DomainCare allows one open session per data directory and shows an error if a second instance tries to open it.

To try a separate demo without changing your current records, choose a new directory:

```sh
java "-Ddomaincare.dataDir=review-data" -jar target/domaincare-hms-1.0.0-SNAPSHOT.jar
```

Use fictional data with the shared demo credentials. Local record files and generated build output are excluded from Git.

## Alignment with the revised design

| Design reference | Current implementation and evidence |
| --- | --- |
| FR1 and NFR3, Table 9 | The current app uses username and password, masked password entry, salted password hashes, and access determined by the stored staff role. The ID-only login shown in older screenshots belongs to an earlier prototype. |
| FR3–FR6, Figure 5 | Phone appointments follow Booked → Confirmed → Checked in → In consultation → Completed. Walk-ins can skip confirmation. A confirmed booking can be cancelled or rescheduled before check-in. Rescheduling returns it to Booked so the revised time can be confirmed. Doctor availability and room changes are blocked if they would strand active bookings. |
| FR8–FR10, §3.3.5 | Dispensing checks stock before saving. Reception enters the medical charge and any eligible no-show penalty, as in the design's invoice examples. DomainCare calculates totals, tracks payments and balances, and rejects overpayment. A tariff schedule would require a separate business rule. |
| FR12 and Table 9 | The current Reports workspace generates date-filtered appointment, no-show and revenue reports, plus the medicines register. The JUnit suite checks report filters, amounts, and persistence. |
