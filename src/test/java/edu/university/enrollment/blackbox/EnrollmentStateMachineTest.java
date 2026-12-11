package edu.university.enrollment.blackbox;

import edu.university.enrollment.*;
import edu.university.enrollment.CourseEnrollment.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** EFSM transitions T01..T13, I01..I15 and critical transition pairs. */
class EnrollmentStateMachineTest {
    private static Participant person(String id) { return new Participant(id, 25, 0, false, true); }
    private static CourseEnrollment course(int capacity) { return new CourseEnrollment(capacity, 1000, false); }
    private static void register(CourseEnrollment c, String id) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(person(id), 99));
        state(c, id, Status.PENDING_PAYMENT, 0, 0);
        assertEquals(950L, c.getPayableAmount(id));
    }
    private static void state(CourseEnrollment c, String id, Status status, int f, long l) {
        assertEquals(status, c.getStatus(id));
        assertEquals(f, c.getFailedAttempts(id));
        assertEquals(l, c.getLockedUntil(id));
    }
    private static void locked(CourseEnrollment c, String id) {
        register(c, id);
        assertEquals(PaymentResult.FAILED, c.pay(id, false, 100));
        state(c, id, Status.PENDING_PAYMENT, 1, 0);
        assertEquals(PaymentResult.FAILED, c.pay(id, false, 101));
        state(c, id, Status.PENDING_PAYMENT, 2, 0);
        assertEquals(PaymentResult.LOCKED, c.pay(id, false, 102));
        state(c, id, Status.LOCKED, 3, 117);
    }
    private static List<String> audit(CourseEnrollment c) { return List.copyOf(c.getAuditLog()); }
    private static void appended(CourseEnrollment c, List<String> before, String... tail) {
        List<String> expected = new ArrayList<>(before);
        expected.addAll(List.of(tail));
        assertEquals(expected, c.getAuditLog());
    }

    // T01
    @Test void invalidRegistration() {
        CourseEnrollment c = course(1);
        state(c, "P", null, 0, 0);
        assertEquals(RegistrationResult.REJECTED, c.register(new Participant("P", 15, 0, false, true), 99));
        state(c, "P", Status.REJECTED, 0, 0);
        assertEquals(0L, c.getPayableAmount("P"));
        assertEquals(List.of("REJECTED:P:AGE_OUT_OF_RANGE"), c.getAuditLog());
        assertEquals(List.of(), c.getWaitlistSnapshot());
    }
    // T02
    @Test void validRegistration() {
        CourseEnrollment c = course(1);
        state(c, "P", null, 0, 0);
        register(c, "P");
        assertEquals(List.of("PAYMENT_REQUIRED:P:950:99"), c.getAuditLog());
    }
    // T03
    @Test void registrationAtFullCapacity() {
        CourseEnrollment c = course(1);
        register(c, "A");
        assertEquals(RegistrationResult.WAITLISTED, c.register(person("P"), 100));
        state(c, "P", Status.WAITLISTED, 0, 0);
        assertEquals(950L, c.getPayableAmount("P"));
        assertEquals(List.of("P"), c.getWaitlistSnapshot());
        assertEquals(List.of("PAYMENT_REQUIRED:A:950:99", "WAITLISTED:P"), c.getAuditLog());
    }
    // T04, also checks reset of a nonzero failure counter.
    @Test void successfulPayment() {
        CourseEnrollment c = course(1);
        register(c, "P");
        assertEquals(PaymentResult.FAILED, c.pay("P", false, 100));
        List<String> before = audit(c);
        assertEquals(PaymentResult.PAID, c.pay("P", true, 101));
        state(c, "P", Status.ENROLLED, 0, 0);
        assertEquals(950L, c.getPayableAmount("P"));
        appended(c, before, "PAYMENT_ACCEPTED:P");
    }
    // T05, BV-19 (first and second failures).
    @Test void firstAndSecondPaymentFailures() {
        CourseEnrollment c = course(1);
        register(c, "P");
        for (int f = 1; f <= 2; f++) {
            List<String> before = audit(c);
            assertEquals(PaymentResult.FAILED, c.pay("P", false, 99 + f));
            state(c, "P", Status.PENDING_PAYMENT, f, 0);
            appended(c, before, "PAYMENT_FAILED:P:" + f);
        }
    }
    // T06, BV-19 (third failure).
    @Test void thirdFailureLocksPayment() {
        CourseEnrollment c = course(1);
        locked(c, "P");
        assertEquals(List.of("PAYMENT_REQUIRED:P:950:99", "PAYMENT_FAILED:P:1", "PAYMENT_FAILED:P:2",
                "PAYMENT_FAILED:P:3", "LOCKED:P:117"), c.getAuditLog());
        assertEquals(950L, c.getPayableAmount("P"));
    }
    // T07: both possible payment inputs while still locked.
    @ParameterizedTest @ValueSource(booleans = {true, false})
    void paymentBeforeLockExpiry(boolean accepted) {
        CourseEnrollment c = course(1);
        locked(c, "P");
        Snapshot before = snapshot(c, "P");
        assertEquals(PaymentResult.LOCKED, c.pay("P", accepted, 116));
        assertEquals(before, snapshot(c, "P"));
    }
    // T08
    @ParameterizedTest @ValueSource(longs = {117, 118})
    void successfulPaymentAfterExpiry(long t) {
        CourseEnrollment c = course(1);
        locked(c, "P");
        List<String> before = audit(c);
        assertEquals(PaymentResult.PAID, c.pay("P", true, t));
        state(c, "P", Status.ENROLLED, 0, 117);
        appended(c, before, "UNLOCKED:P", "PAYMENT_ACCEPTED:P");
    }
    // T09
    @ParameterizedTest @ValueSource(longs = {117, 118})
    void failedPaymentAfterExpiry(long t) {
        CourseEnrollment c = course(1);
        locked(c, "P");
        List<String> before = audit(c);
        assertEquals(PaymentResult.LOCKED, c.pay("P", false, t));
        state(c, "P", Status.LOCKED, 4, t + 15);
        appended(c, before, "UNLOCKED:P", "PAYMENT_FAILED:P:4", "LOCKED:P:" + (t + 15));
    }
    // T10, EP-51
    @Test void cancelPendingEnrollment() {
        CourseEnrollment c = course(1);
        register(c, "P");
        assertEquals(PaymentResult.FAILED, c.pay("P", false, 100));
        List<String> before = audit(c);
        assertEquals(CancelResult.CANCELLED, c.cancel("P"));
        state(c, "P", Status.CANCELLED, 1, 0);
        assertEquals(950L, c.getPayableAmount("P"));
        appended(c, before, "CANCELLED:P");
        register(c, "N");
    }
    // T11, EP-52
    @Test void cancelWaitlistedEnrollment() {
        CourseEnrollment c = course(1);
        register(c, "A");
        assertEquals(RegistrationResult.WAITLISTED, c.register(person("P"), 100));
        assertEquals(RegistrationResult.WAITLISTED, c.register(person("Q"), 100));
        List<String> before = audit(c);
        assertEquals(CancelResult.CANCELLED, c.cancel("P"));
        state(c, "P", Status.CANCELLED, 0, 0);
        state(c, "Q", Status.WAITLISTED, 0, 0);
        assertEquals(List.of("Q"), c.getWaitlistSnapshot());
        appended(c, before, "CANCELLED:P");
        assertEquals(PaymentResult.PAID, c.pay("A", true, 101));
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        state(c, "Q", Status.PENDING_PAYMENT, 0, 0);
        state(c, "P", Status.CANCELLED, 0, 0);
    }
    // T12, EP-48
    @Test void cancelPaidEnrollment() {
        CourseEnrollment c = course(1);
        register(c, "P");
        assertEquals(PaymentResult.PAID, c.pay("P", true, 100));
        List<String> before = audit(c);
        assertEquals(CancelResult.REFUNDED, c.cancel("P"));
        state(c, "P", Status.CANCELLED, 0, 0);
        assertEquals(List.of(), c.getWaitlistSnapshot());
        appended(c, before, "REFUNDED:P");
    }
    // T13
    @Test void refundPromotesWaitlistedParticipant() {
        CourseEnrollment c = course(1);
        register(c, "A");
        assertEquals(PaymentResult.PAID, c.pay("A", true, 100));
        assertEquals(RegistrationResult.WAITLISTED, c.register(person("P"), 101));
        assertEquals(RegistrationResult.WAITLISTED, c.register(person("Q"), 102));
        List<String> before = audit(c);
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        state(c, "A", Status.CANCELLED, 0, 0);
        state(c, "P", Status.PENDING_PAYMENT, 0, 0);
        state(c, "Q", Status.WAITLISTED, 0, 0);
        assertEquals(List.of("Q"), c.getWaitlistSnapshot());
        assertEquals(950L, c.getPayableAmount("P"));
        appended(c, before, "REFUNDED:A", "PROMOTED:P");
    }

    // Immutable observable snapshot of the target and shared state. Copies the live audit view.
    private record Snapshot(Status status, int failed, long lockedUntil, Long amount, int capacity,
                            List<String> queue, List<String> log) {}
    private static Snapshot snapshot(CourseEnrollment c, String id) {
        Status q = c.getStatus(id);
        Long amount = q == null ? null : c.getPayableAmount(id);
        return new Snapshot(q, c.getFailedAttempts(id), c.getLockedUntil(id), amount,
                c.getCapacity(), List.copyOf(c.getWaitlistSnapshot()), audit(c));
    }
    // NEW is a conceptual state (no record). Only public operations prepare other states.
    private static CourseEnrollment inState(Status q) {
        CourseEnrollment c = course(1);
        switch (q) {
            case NEW -> { state(c, "P", null, 0, 0); }
            case PENDING_PAYMENT -> register(c, "P");
            case ENROLLED -> { register(c, "P"); assertEquals(PaymentResult.PAID, c.pay("P", true, 100)); }
            case WAITLISTED -> { register(c, "A"); assertEquals(RegistrationResult.WAITLISTED, c.register(person("P"), 100)); }
            case LOCKED -> locked(c, "P");
            case CANCELLED -> { register(c, "P"); assertEquals(CancelResult.CANCELLED, c.cancel("P")); }
            case REJECTED -> assertEquals(RegistrationResult.REJECTED, c.register(new Participant("P", 15, 0, false, true), 99));
        }
        assertEquals(q == Status.NEW ? null : q, c.getStatus("P"));
        return c;
    }
    // I03,I04,I06,I08,I10,I13
    @ParameterizedTest @CsvSource({"I03,PENDING_PAYMENT", "I04,ENROLLED", "I06,WAITLISTED", "I08,LOCKED", "I10,CANCELLED", "I13,REJECTED"})
    void duplicateRegistrationPreservesState(String transition, Status q) {
        CourseEnrollment c = inState(q);
        Snapshot before = snapshot(c, "P");
        Snapshot other = snapshot(c, "A");
        assertEquals(RegistrationResult.ALREADY_PROCESSED, c.register(new Participant(" P ", 15, -1, true, false), 118), transition);
        assertEquals(before, snapshot(c, "P"), transition);
        assertEquals(other, snapshot(c, "A"), transition);
    }
    // I01,I05,I07,I11,I14, EP-54..55; both bank outcomes.
    @ParameterizedTest @CsvSource({"I01,NEW", "I05,ENROLLED", "I07,WAITLISTED", "I11,CANCELLED", "I14,REJECTED"})
    void illegalPaymentPreservesState(String transition, Status q) {
        CourseEnrollment c = inState(q);
        Snapshot before = snapshot(c, "P");
        Snapshot other = snapshot(c, "A");
        for (boolean accepted : new boolean[]{true, false}) {
            assertEquals(PaymentResult.NOT_PAYABLE, c.pay("P", accepted, 118), transition);
            assertEquals(before, snapshot(c, "P"), transition);
            assertEquals(other, snapshot(c, "A"), transition);
        }
    }
    // I02,I09,I12,I15, EP-53,63..65
    @ParameterizedTest @CsvSource({"I02,NEW", "I09,LOCKED", "I12,CANCELLED", "I15,REJECTED"})
    void illegalCancellationPreservesState(String transition, Status q) {
        CourseEnrollment c = inState(q);
        Snapshot before = snapshot(c, "P");
        Snapshot other = snapshot(c, "A");
        assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel("P"), transition);
        assertEquals(before, snapshot(c, "P"), transition);
        assertEquals(other, snapshot(c, "A"), transition);
    }

    // TP01 = T09 -> T08; EP-62, BV-19.
    @Test void relockThenSuccessfulPayment() {
        CourseEnrollment c = course(1);
        locked(c, "P");
        List<String> before = audit(c);
        assertEquals(PaymentResult.LOCKED, c.pay("P", false, 117));
        state(c, "P", Status.LOCKED, 4, 132);
        assertEquals(PaymentResult.PAID, c.pay("P", true, 132));
        state(c, "P", Status.ENROLLED, 0, 132);
        appended(c, before, "UNLOCKED:P", "PAYMENT_FAILED:P:4", "LOCKED:P:132", "UNLOCKED:P", "PAYMENT_ACCEPTED:P");
    }
    // TP02 = T13 -> T04
    @Test void promotedParticipantCanPay() {
        CourseEnrollment c = course(1);
        register(c, "A");
        assertEquals(PaymentResult.PAID, c.pay("A", true, 100));
        Participant p = new ScholarshipParticipant("P", 25, 0, false, true, 40, false);
        assertEquals(RegistrationResult.WAITLISTED, c.register(p, 101));
        assertEquals(600L, c.getPayableAmount("P"));
        List<String> before = audit(c);
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        state(c, "P", Status.PENDING_PAYMENT, 0, 0);
        assertEquals(List.of(), c.getWaitlistSnapshot());
        assertEquals(600L, c.getPayableAmount("P"));
        assertEquals(PaymentResult.PAID, c.pay("P", true, 102));
        state(c, "P", Status.ENROLLED, 0, 0);
        assertEquals(600L, c.getPayableAmount("P"));
        appended(c, before, "REFUNDED:A", "PROMOTED:P", "PAYMENT_ACCEPTED:P");
    }
    // TP03 = T04 -> T12
    @Test void successfulPaymentThenRefund() {
        CourseEnrollment c = course(1);
        register(c, "P");
        List<String> before = audit(c);
        assertEquals(PaymentResult.PAID, c.pay("P", true, 100));
        state(c, "P", Status.ENROLLED, 0, 0);
        assertEquals(CancelResult.REFUNDED, c.cancel("P"));
        state(c, "P", Status.CANCELLED, 0, 0);
        appended(c, before, "PAYMENT_ACCEPTED:P", "REFUNDED:P");
        register(c, "N");
    }

    // EP-45..47, BV-17: C=2, N=0,1,2. N=3 is infeasible under the normal sequential model.
    @ParameterizedTest @EnumSource(value = Status.class, names = {"PENDING_PAYMENT", "ENROLLED", "LOCKED", "CANCELLED", "REJECTED", "WAITLISTED"})
    void capacityAndActiveStates(Status q) {
        CourseEnrollment c = course(2);
        if (q == Status.WAITLISTED) {
            register(c, "A"); register(c, "B");
            assertEquals(RegistrationResult.WAITLISTED, c.register(person("P"), 100));
            assertEquals(CancelResult.CANCELLED, c.cancel("A"));
            // B occupies one place, P does not. A pending cancellation does not promote P.
            assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(person("N"), 101));
            assertEquals(List.of("P"), c.getWaitlistSnapshot());
            return;
        }
        if (q == Status.LOCKED) locked(c, "P");
        else if (q == Status.REJECTED) assertEquals(RegistrationResult.REJECTED, c.register(new Participant("P", 15, 0, false, true), 99));
        else {
            register(c, "P");
            if (q == Status.ENROLLED) assertEquals(PaymentResult.PAID, c.pay("P", true, 100));
            if (q == Status.CANCELLED) assertEquals(CancelResult.CANCELLED, c.cancel("P"));
        }
        assertEquals(q, c.getStatus("P"));
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(person("Q"), 103));
        boolean active = q == Status.PENDING_PAYMENT || q == Status.ENROLLED || q == Status.LOCKED;
        assertEquals(active ? RegistrationResult.WAITLISTED : RegistrationResult.PAYMENT_REQUIRED, c.register(person("N"), 104));
    }
    // EP-48..50, BV-18
    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void refundPromotionByQueueSize(int n) {
        CourseEnrollment c = course(1);
        register(c, "A");
        assertEquals(PaymentResult.PAID, c.pay("A", true, 100));
        for (int i = 1; i <= n; i++) assertEquals(RegistrationResult.WAITLISTED, c.register(person("Q" + i), 101));
        List<String> before = audit(c);
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        state(c, "A", Status.CANCELLED, 0, 0);
        if (n == 0) {
            assertEquals(List.of(), c.getWaitlistSnapshot());
            appended(c, before, "REFUNDED:A");
        } else {
            state(c, "Q1", Status.PENDING_PAYMENT, 0, 0);
            appended(c, before, "REFUNDED:A", "PROMOTED:Q1");
            assertEquals(n == 2 ? List.of("Q2") : List.of(), c.getWaitlistSnapshot());
            if (n == 2) state(c, "Q2", Status.WAITLISTED, 0, 0);
        }
    }
    // EP-51: existing queue is not promoted by pending cancellation.
    @Test void pendingCancellationDoesNotPromote() {
        CourseEnrollment c = course(1);
        register(c, "A");
        assertEquals(RegistrationResult.WAITLISTED, c.register(person("P"), 100));
        List<String> before = audit(c);
        assertEquals(CancelResult.CANCELLED, c.cancel("A"));
        state(c, "P", Status.WAITLISTED, 0, 0);
        assertEquals(List.of("P"), c.getWaitlistSnapshot());
        appended(c, before, "CANCELLED:A");
        register(c, "N");
        assertEquals(List.of("P"), c.getWaitlistSnapshot());
        state(c, "P", Status.WAITLISTED, 0, 0);
    }
    // EP-60..62, BV-20 are also checked explicitly by T07/T08/T09 methods.
    @ParameterizedTest @CsvSource({"116,true", "116,false", "117,true", "117,false", "118,true", "118,false"})
    void lockExpiryBoundaries(long t, boolean accepted) {
        CourseEnrollment c = course(1);
        locked(c, "P");
        List<String> before = audit(c);
        PaymentResult result = c.pay("P", accepted, t);
        if (t < 117) {
            assertEquals(PaymentResult.LOCKED, result);
            state(c, "P", Status.LOCKED, 3, 117);
            assertEquals(before, c.getAuditLog());
        } else if (accepted) {
            assertEquals(PaymentResult.PAID, result);
            state(c, "P", Status.ENROLLED, 0, 117);
            appended(c, before, "UNLOCKED:P", "PAYMENT_ACCEPTED:P");
        } else {
            assertEquals(PaymentResult.LOCKED, result);
            state(c, "P", Status.LOCKED, 4, t + 15);
            appended(c, before, "UNLOCKED:P", "PAYMENT_FAILED:P:4", "LOCKED:P:" + (t + 15));
        }
    }
    // EP-72..73, BV-21. Characterizes actual long wraparound.
    @ParameterizedTest @CsvSource({"9223372036854775791,9223372036854775806", "9223372036854775792,9223372036854775807", "9223372036854775793,-9223372036854775808"})
    void lockDeadlineOverflowBoundary(long t, long deadline) {
        CourseEnrollment c = course(1);
        register(c, "P");
        assertEquals(PaymentResult.FAILED, c.pay("P", false, t - 2));
        assertEquals(PaymentResult.FAILED, c.pay("P", false, t - 1));
        assertEquals(PaymentResult.LOCKED, c.pay("P", false, t));
        state(c, "P", Status.LOCKED, 3, deadline);
        assertEquals("LOCKED:P:" + deadline, c.getAuditLog().get(c.getAuditLog().size() - 1));
        // If the deadline wrapped, even the same timestamp admits a successful payment.
        if (deadline < 0) {
            assertEquals(PaymentResult.PAID, c.pay("P", true, t));
            state(c, "P", Status.ENROLLED, 0, deadline);
        }
    }
    @Test void expiredLockIsNotAutomaticallyCleared() {
        CourseEnrollment c = course(2);
        locked(c, "P");
        register(c, "Q");
        assertEquals(PaymentResult.PAID, c.pay("Q", true, 118));
        state(c, "P", Status.LOCKED, 3, 117);
        Snapshot before = snapshot(c, "P");
        assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel("P"));
        assertEquals(before, snapshot(c, "P"));
        assertEquals(PaymentResult.PAID, c.pay("P", true, 118));
        state(c, "P", Status.ENROLLED, 0, 117);
    }
}
