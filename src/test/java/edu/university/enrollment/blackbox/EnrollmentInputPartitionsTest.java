package edu.university.enrollment.blackbox;

import edu.university.enrollment.*;
import edu.university.enrollment.CourseEnrollment.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** EP/BVA: public API only. Expected values are derived from the documented model. */
class EnrollmentInputPartitionsTest {
    private static CourseEnrollment course() { return new CourseEnrollment(10, 1000, false); }
    private static Participant person(String id) { return new Participant(id, 25, 0, false, true); }
    private static void rejected(CourseEnrollment c, Participant p, String reason) {
        assertEquals(RegistrationResult.REJECTED, c.register(p, 0));
        assertEquals(Status.REJECTED, c.getStatus(p.getId()));
        assertEquals(0L, c.getPayableAmount(p.getId()));
        assertEquals(0, c.getFailedAttempts(p.getId()));
        assertEquals(0L, c.getLockedUntil(p.getId()));
        assertEquals(List.of(), c.getWaitlistSnapshot());
        assertEquals(List.of("REJECTED:" + p.getId() + ":" + reason), c.getAuditLog());
    }
    private static void accepted(CourseEnrollment c, Participant p, long amount) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, 0));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus(p.getId()));
        assertEquals(amount, c.getPayableAmount(p.getId()));
        assertEquals(0, c.getFailedAttempts(p.getId()));
        assertEquals(0L, c.getLockedUntil(p.getId()));
        assertEquals(List.of(), c.getWaitlistSnapshot());
        assertEquals(List.of("PAYMENT_REQUIRED:" + p.getId() + ":" + amount + ":0"), c.getAuditLog());
    }

    // EP-01..02, BV-01
    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void capacityBoundaries(int capacity) {
        if (capacity == 0) assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(capacity, 1000, false));
        else assertEquals(capacity, new CourseEnrollment(capacity, 1000, false).getCapacity());
    }

    // EP-03..05, BV-02
    @ParameterizedTest @ValueSource(longs = {-1, 0, 1})
    void basePriceBoundaries(long price) {
        if (price < 0) assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(1, price, false));
        else accepted(new CourseEnrollment(1, price, false), person("P"), price);
    }

    // EP-06,07,66,67
    @Test void nullParticipantRejected() {
        CourseEnrollment c = course();
        assertThrows(NullPointerException.class, () -> c.register(null, 0));
        assertThrows(NullPointerException.class, () -> c.calculatePayableAmount(null));
        assertEquals(List.of(), c.getAuditLog());
        assertEquals(List.of(), c.getWaitlistSnapshot());
        assertEquals(950L, c.calculatePayableAmount(person("P")));
        assertEquals(List.of(), c.getAuditLog());
        accepted(c, person("P"), 950);
    }

    // EP-08
    @Test void nullIdRejected() {
        assertThrows(NullPointerException.class, () -> person(null));
        assertThrows(NullPointerException.class, () -> new ScholarshipParticipant(null, 25, 0, false, true, 10, false));
    }

    // EP-09..11, BV-03: lengths 0, 1, 2; ASCII trim and Unicode blank.
    @ParameterizedTest @ValueSource(strings = {"", " ", "\t", "\u2003", "A", "AB", " A "})
    void identifierPartitions(String raw) {
        CourseEnrollment c = course();
        Participant p = person(raw);
        assertEquals(raw.trim(), p.getId());
        if (p.getId().isBlank()) rejected(c, p, "EMPTY_ID");
        else accepted(c, p, 950);
        List<String> before = List.copyOf(c.getAuditLog());
        Status status = c.getStatus(p.getId());
        assertEquals(RegistrationResult.ALREADY_PROCESSED, c.register(person(raw), 1));
        assertEquals(status, c.getStatus(p.getId()));
        assertEquals(before, c.getAuditLog());
    }

    // EP-12..14, BV-04..05
    @ParameterizedTest @CsvSource({"15,false", "16,true", "17,true", "99,true", "100,true", "101,false"})
    void ageBoundaries(int age, boolean valid) {
        Participant p = new Participant("P", age, 0, false, true);
        if (valid) accepted(course(), p, 950); else rejected(course(), p, "AGE_OUT_OF_RANGE");
    }

    // EP-15..16
    @ParameterizedTest @ValueSource(booleans = {true, false})
    void blacklistPartitions(boolean blacklisted) {
        Participant p = new Participant("P", 25, 0, blacklisted, true);
        if (blacklisted) rejected(course(), p, "BLACKLISTED"); else accepted(course(), p, 950);
    }

    // EP-17..19, BV-06; placement=false isolates base discount.
    @ParameterizedTest @CsvSource({"-1,-1", "0,950", "1,850"})
    void historyValidationBoundaries(int history, long amount) {
        Participant p = new Participant("P", 25, history, false, false);
        if (history < 0) rejected(course(), p, "INVALID_HISTORY"); else accepted(course(), p, amount);
    }

    // EP-20..22, BV-08..09
    @ParameterizedTest @CsvSource({"-1,-1", "0,950", "1,950", "99,10", "100,0", "101,-1"})
    void scholarshipValidationBoundaries(int percent, long amount) {
        Participant p = new ScholarshipParticipant("P", 25, 0, false, true, percent, false);
        if (amount < 0) rejected(course(), p, "INVALID_SCHOLARSHIP"); else accepted(course(), p, amount);
    }

    // EP-23..25
    @ParameterizedTest @CsvSource({"false,false,true", "false,true,true", "true,true,true", "true,false,false"})
    void regularPrerequisitePartitions(boolean advanced, boolean passed, boolean valid) {
        CourseEnrollment c = new CourseEnrollment(1, 1000, advanced);
        Participant p = new Participant("P", 25, 0, false, passed);
        assertEquals(valid, p.satisfiesCoursePrerequisite(advanced));
        if (valid) accepted(c, p, 950); else rejected(c, p, "PREREQUISITE");
    }

    // EP-26..29; all boolean combinations for the three inputs.
    @ParameterizedTest @CsvSource({
        "false,false,false,true", "false,false,true,true", "false,true,false,true", "false,true,true,true",
        "true,true,false,true", "true,true,true,true", "true,false,true,true", "true,false,false,false"})
    void scholarshipPrerequisitePartitions(boolean advanced, boolean passed, boolean waiver, boolean valid) {
        CourseEnrollment c = new CourseEnrollment(1, 1000, advanced);
        Participant p = new ScholarshipParticipant("P", 25, 0, false, passed, 10, waiver);
        assertEquals(valid, p.satisfiesCoursePrerequisite(advanced));
        if (valid) accepted(c, p, 900); else rejected(c, p, "PREREQUISITE");
    }

    @Test void validationPriority() {
        CourseEnrollment c = new CourseEnrollment(10, 1000, true);
        Participant[] ps = {
            new Participant(" ", 15, -1, true, false),
            new Participant("P1", 15, -1, true, false),
            new Participant("P2", 25, -1, true, false),
            new Participant("P3", 25, -1, false, false),
            new ScholarshipParticipant("P4", 25, 0, false, false, 101, false),
            new ScholarshipParticipant("P5", 25, 0, false, true, 101, false)
        };
        for (Participant p : ps) {
            assertEquals(RegistrationResult.REJECTED, c.register(p, 0));
            assertEquals(Status.REJECTED, c.getStatus(p.getId()));
        }
        assertEquals(List.of("REJECTED::EMPTY_ID", "REJECTED:P1:AGE_OUT_OF_RANGE", "REJECTED:P2:BLACKLISTED",
                "REJECTED:P3:INVALID_HISTORY", "REJECTED:P4:PREREQUISITE", "REJECTED:P5:INVALID_SCHOLARSHIP"), c.getAuditLog());
    }

    // EP-30..31, BV-07
    @ParameterizedTest @CsvSource({"-1,5,950", "0,5,950", "1,15,850", "2,15,850"})
    void regularBaseDiscountBoundaries(int history, int discount, long amount) {
        Participant p = new Participant("P", 25, history, false, false);
        assertEquals(discount, p.getMaximumDiscountPercent());
        assertEquals(amount, course().calculatePayableAmount(p));
    }

    // EP-32..34, BV-12..13
    @ParameterizedTest @CsvSource({"0,4,5,950", "0,5,5,950", "0,6,6,940", "1,14,15,850", "1,15,15,850", "1,16,16,840"})
    void scholarshipBaseDiscountBoundaries(int history, int percent, int discount, long amount) {
        Participant p = new ScholarshipParticipant("P", 25, history, false, false, percent, false);
        assertEquals(discount, p.getMaximumDiscountPercent());
        assertEquals(amount, course().calculatePayableAmount(p));
    }

    // EP-35..39
    @ParameterizedTest @CsvSource({"0,true,25,false,950", "1,false,25,false,850", "1,true,25,false,750",
        "1,true,31,true,750", "1,true,31,false,850", "0,false,25,true,900", "1,false,31,true,850"})
    void loyaltyPartitions(int history, boolean passed, int age, boolean scholarship, long amount) {
        Participant p = scholarship ? new ScholarshipParticipant("P", age, history, false, passed, 10, false)
                : new Participant("P", age, history, false, passed);
        assertEquals(amount, course().calculatePayableAmount(p));
    }

    // BV-10..11, dependent age boundary
    @ParameterizedTest @CsvSource({"29,false,750", "30,false,750", "31,false,850", "29,true,750", "30,true,750", "31,true,750"})
    void loyaltyAgeByParticipantType(int age, boolean scholarship, long amount) {
        Participant p = scholarship ? new ScholarshipParticipant("P", age, 1, false, true, 10, false)
                : new Participant("P", age, 1, false, true);
        assertEquals(amount, course().calculatePayableAmount(p));
    }

    // EP-40..42, BV-14
    @ParameterizedTest @CsvSource({"89,10", "90,0", "91,0"})
    void loyaltyDiscountCapBoundaries(int percent, long amount) {
        Participant p = new ScholarshipParticipant("P", 25, 1, false, true, percent, false);
        assertEquals(amount, course().calculatePayableAmount(p));
    }

    // EP-40..42,66..67, BV-22: direct pricing is not registration validation.
    @ParameterizedTest @CsvSource({"-1,950", "99,10", "100,0", "101,0"})
    void directPricingInvalidScholarship(int percent, long amount) {
        CourseEnrollment c = course();
        Participant p = new ScholarshipParticipant("P", 25, 0, false, true, percent, false);
        assertEquals(amount, c.calculatePayableAmount(p));
        assertNull(c.getStatus("P"));
        assertEquals(List.of(), c.getAuditLog());
        if (percent < 0 || percent > 100) rejected(c, p, "INVALID_SCHOLARSHIP"); else accepted(c, p, amount);
    }

    // EP-43..44, BV-16: characterization of observed overflow, not a desired pricing policy.
    @ParameterizedTest @CsvSource({"1844674407370955160,1752440687002407402", "1844674407370955161,1752440687002407403", "1844674407370955162,1936908127739502920"})
    void priceMultiplicationOverflowBoundary(long price, long amount) {
        assertEquals(amount, new CourseEnrollment(1, price, false).calculatePayableAmount(person("P")));
    }

    // EP-68..69: raw IDs are not normalized by lookup APIs.
    @Test void lookupByExactIdentifier() {
        CourseEnrollment c = course();
        accepted(c, person(" P "), 950);
        List<String> before = List.copyOf(c.getAuditLog());
        for (String id : new String[]{" P ", "unknown", null}) {
            assertNull(c.getStatus(id));
            assertEquals(0, c.getFailedAttempts(id));
            assertEquals(0L, c.getLockedUntil(id));
            assertThrows(IllegalArgumentException.class, () -> c.getPayableAmount(id));
            assertEquals(PaymentResult.NOT_PAYABLE, c.pay(id, true, 1));
            assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel(id));
        }
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("P"));
        assertEquals(950L, c.getPayableAmount("P"));
        assertEquals(before, c.getAuditLog());
    }

    // EP-70..71
    @ParameterizedTest @ValueSource(longs = {-1, 0, 1})
    void registrationTimeIsNotValidated(long t) {
        CourseEnrollment c = course();
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(person("P"), t));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("P"));
        assertEquals(List.of("PAYMENT_REQUIRED:P:950:" + t), c.getAuditLog());
    }

    // EP-74..75, BV-15
    @ParameterizedTest @CsvSource({"19,19", "20,19", "21,20"})
    void integerDiscountRounding(long price, long amount) {
        assertEquals(amount, new CourseEnrollment(1, price, false).calculatePayableAmount(person("P")));
    }

    // EP-76..77
    @ParameterizedTest @CsvSource({"0,0,0", "1000,100,0", "1000,5,950"})
    void zeroAmountStillRequiresPayment(long price, int percent, long amount) {
        CourseEnrollment c = new CourseEnrollment(1, price, false);
        accepted(c, new ScholarshipParticipant("P", 25, 0, false, true, percent, false), amount);
        assertEquals(PaymentResult.PAID, c.pay("P", true, 1));
        assertEquals(Status.ENROLLED, c.getStatus("P"));
        assertEquals(amount, c.getPayableAmount("P"));
    }

    // BV-23: numeric representability endpoints (outside-type neighbors cannot be passed).
    @ParameterizedTest @ValueSource(ints = {Integer.MIN_VALUE, Integer.MIN_VALUE + 1, Integer.MAX_VALUE - 1, Integer.MAX_VALUE})
    void numericCapacityLimits(int capacity) {
        if (capacity < 1) assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(capacity, 0, false));
        else assertEquals(capacity, new CourseEnrollment(capacity, 0, false).getCapacity());
    }
    @ParameterizedTest @ValueSource(longs = {Long.MIN_VALUE, Long.MIN_VALUE + 1, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void numericConstructorLimits(long price) {
        if (price < 0) assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(1, price, false));
        else assertEquals(1, new CourseEnrollment(1, price, false).getCapacity());
    }
}
