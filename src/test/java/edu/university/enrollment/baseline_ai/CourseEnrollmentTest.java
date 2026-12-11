package edu.university.enrollment.baseline_ai;

import edu.university.enrollment.*;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static edu.university.enrollment.CourseEnrollment.Status;
import static edu.university.enrollment.CourseEnrollment.RegistrationResult;
import static edu.university.enrollment.CourseEnrollment.PaymentResult;
import static edu.university.enrollment.CourseEnrollment.CancelResult;

class CourseEnrollmentTest {
    private static Participant p(String id) { return new Participant(id, 25, 0, false, true); }
    private static CourseEnrollment course(int capacity) { return new CourseEnrollment(capacity, 1000, false); }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0})
    void invalidCapacity(int capacity) {
        assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(capacity, 1000, false));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, Integer.MAX_VALUE})
    void validCapacity(int capacity) { assertEquals(capacity, course(capacity).getCapacity()); }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1})
    void negativeBasePrice(long price) {
        assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(1, price, false));
    }

    @ParameterizedTest
    @CsvSource({"0,0", "1,1", "19,19", "20,19", "21,20", "101,96"})
    void priceUsesIntegerDiscountDivision(long base, long expected) {
        assertEquals(expected, new CourseEnrollment(1, base, false).calculatePayableAmount(p("P")));
    }

    @Test void maximumBasePriceIsAcceptedByConstructor() {
        assertEquals(1, new CourseEnrollment(1, Long.MAX_VALUE, false).getCapacity());
    }

    @ParameterizedTest @ValueSource(strings = {"A", "AB"})
    void nonBlankIdLengthBoundaries(String id) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, course(1).register(p(id), 10));
    }

    @Test void nullParticipantThrowsWithoutMutation() {
        CourseEnrollment c = course(1);
        assertThrows(NullPointerException.class, () -> c.register(null, 10));
        assertThrows(NullPointerException.class, () -> c.calculatePayableAmount((Participant) null));
        assertTrue(c.getAuditLog().isEmpty());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    static Stream<Arguments> invalidParticipants() {
        return Stream.of(
            Arguments.of(new Participant("   ", 25, 0, false, true), false, "EMPTY_ID"),
            Arguments.of(new Participant("\u2003", 25, 0, false, true), false, "EMPTY_ID"),
            Arguments.of(new Participant("A", 15, 0, false, true), false, "AGE_OUT_OF_RANGE"),
            Arguments.of(new Participant("A", 101, 0, false, true), false, "AGE_OUT_OF_RANGE"),
            Arguments.of(new Participant("B", 25, 0, true, true), false, "BLACKLISTED"),
            Arguments.of(new Participant("H", 25, -1, false, true), false, "INVALID_HISTORY"),
            Arguments.of(new Participant("P", 25, 0, false, false), true, "PREREQUISITE"),
            Arguments.of(new ScholarshipParticipant("S", 25, 0, false, false, 40, false), true, "PREREQUISITE"),
            Arguments.of(new ScholarshipParticipant("S", 25, 0, false, true, -1, false), false, "INVALID_SCHOLARSHIP"),
            Arguments.of(new ScholarshipParticipant("S", 25, 0, false, true, 101, false), false, "INVALID_SCHOLARSHIP"),
            Arguments.of(new ScholarshipParticipant(" ", 15, -1, true, false, -1, false), true, "EMPTY_ID"),
            Arguments.of(new ScholarshipParticipant("S", 15, -1, true, false, -1, false), true, "AGE_OUT_OF_RANGE"),
            Arguments.of(new ScholarshipParticipant("S", 25, -1, true, false, -1, false), true, "BLACKLISTED"),
            Arguments.of(new ScholarshipParticipant("S", 25, -1, false, false, -1, false), true, "INVALID_HISTORY"),
            Arguments.of(new ScholarshipParticipant("S", 25, 0, false, false, -1, false), true, "PREREQUISITE")
        );
    }

    @ParameterizedTest @MethodSource("invalidParticipants")
    void registrationRejectsAndAuditsFirstReason(Participant participant, boolean advanced, String reason) {
        CourseEnrollment c = new CourseEnrollment(1, 1000, advanced);
        String id = participant.getId();
        assertEquals(RegistrationResult.REJECTED, c.register(participant, 10));
        assertEquals(Status.REJECTED, c.getStatus(id));
        assertEquals(0L, c.getPayableAmount(id));
        assertEquals(List.of("REJECTED:" + id + ":" + reason), c.getAuditLog());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p("VALID"), 11));
    }

    @ParameterizedTest @ValueSource(ints = {16, 17, 99, 100})
    void validAgeBoundaries(int age) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                course(1).register(new Participant("P", age, 0, false, true), 10));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void validHistoryBoundaries(int history) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                course(1).register(new Participant("P", 25, history, false, true), 10));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 99, 100})
    void validScholarshipBoundaries(int percent) {
        CourseEnrollment c = course(1);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                c.register(new ScholarshipParticipant("S", 25, 0, false, true, percent, false), 10));
        assertEquals(1000L - 10L * Math.max(5, percent), c.getPayableAmount("S"));
    }

    @Test void validPrerequisiteAlternatives() {
        CourseEnrollment basic = course(1);
        CourseEnrollment advanced = new CourseEnrollment(2, 1000, true);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                basic.register(new Participant("B", 25, 0, false, false), 10));
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, advanced.register(p("P"), 10));
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, advanced.register(
                new ScholarshipParticipant("S", 25, 0, false, false, 40, true), 10));
    }

    @ParameterizedTest
    @CsvSource({"0,true,25,950", "1,true,25,750", "1,false,25,850", "1,true,29,750",
                "1,true,30,750", "1,true,31,850", "0,false,31,950"})
    void regularPricing(int history, boolean passed, int age, long expected) {
        assertEquals(expected, course(1).calculatePayableAmount(new Participant("P", age, history, false, passed)));
    }

    @ParameterizedTest
    @CsvSource({"0,false,40,0,950", "0,true,40,40,600", "1,false,40,40,600", "1,true,40,40,500",
                "1,true,25,10,750", "1,true,40,89,10", "1,true,40,90,0", "1,true,40,91,0",
                "1,true,40,100,0", "0,true,40,100,0", "1,true,40,0,750"})
    void scholarshipPricing(int history, boolean passed, int age, int percent, long expected) {
        assertEquals(expected, course(1).calculatePayableAmount(
                new ScholarshipParticipant("S", age, history, false, passed, percent, false)));
    }

    @Test void directPricingDoesNotRunRegistrationValidation() {
        CourseEnrollment c = course(1);
        Participant invalid = new ScholarshipParticipant("S", 25, 0, false, true, 101, false);
        assertEquals(0L, c.calculatePayableAmount(invalid));
        assertEquals(RegistrationResult.REJECTED, c.register(invalid, 10));
    }

    @Test void capacityBoundariesAndStoredAmounts() {
        CourseEnrollment c = course(2);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p("A"), 10)); // active before = 0
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p("B"), 11)); // C-1
        assertEquals(RegistrationResult.WAITLISTED, c.register(p("C"), 12)); // C
        assertEquals(RegistrationResult.WAITLISTED, c.register(p("D"), 13)); // still C
        assertEquals(List.of("C", "D"), c.getWaitlistSnapshot());
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("A"));
        assertEquals(Status.WAITLISTED, c.getStatus("C"));
        assertEquals(950L, c.getPayableAmount("A"));
        assertEquals(950L, c.getPayableAmount("C"));
        assertEquals(List.of("PAYMENT_REQUIRED:A:950:10", "PAYMENT_REQUIRED:B:950:11", "WAITLISTED:C", "WAITLISTED:D"), c.getAuditLog());
    }

    @Test void validationPrecedesCapacityCheck() {
        CourseEnrollment c = course(1);
        c.register(p("A"), 10);
        assertEquals(RegistrationResult.REJECTED, c.register(new Participant("B", 15, 0, false, true), 11));
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    @Test void duplicateIdInEveryStoredStateIsAlreadyProcessed() {
        CourseEnrollment c = course(3);
        c.register(p("pending"), 10);
        c.register(p("paid"), 10); c.pay("paid", true, 10);
        c.register(p("locked"), 10); lock(c, "locked");
        c.register(p("waiting"), 10);
        c.register(new Participant("rejected", 15, 0, false, true), 10);
        c.register(p("cancelled"), 10); c.cancel("cancelled");
        for (String id : List.of("pending", "paid", "locked", "waiting", "rejected", "cancelled")) {
            Status before = c.getStatus(id);
            List<String> audit = List.copyOf(c.getAuditLog());
            assertEquals(RegistrationResult.ALREADY_PROCESSED, c.register(new Participant(" " + id + " ", 15, 0, true, false), 20));
            assertEquals(before, c.getStatus(id));
            assertEquals(audit, c.getAuditLog());
        }
        assertEquals(List.of("waiting"), c.getWaitlistSnapshot());
    }

    @Test void successfulPaymentResetsFailuresAndRemainsCapacityActive() {
        CourseEnrollment c = course(1);
        c.register(p("P"), 10);
        assertEquals(PaymentResult.FAILED, c.pay("P", false, 11));
        assertEquals(1, c.getFailedAttempts("P"));
        assertEquals(PaymentResult.PAID, c.pay("P", true, 12));
        assertEquals(Status.ENROLLED, c.getStatus("P"));
        assertEquals(0, c.getFailedAttempts("P"));
        assertEquals(RegistrationResult.WAITLISTED, c.register(p("Q"), 13));
        assertEquals(List.of("PAYMENT_REQUIRED:P:950:10", "PAYMENT_FAILED:P:1", "PAYMENT_ACCEPTED:P", "WAITLISTED:Q"), c.getAuditLog());
    }

    @Test void zeroPriceStillRequiresPayment() {
        CourseEnrollment c = new CourseEnrollment(1, 0, false);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p("P"), 10));
        assertEquals(0L, c.getPayableAmount("P"));
        assertEquals(PaymentResult.PAID, c.pay("P", true, 11));
    }

    private static void lock(CourseEnrollment c, String id) {
        assertEquals(PaymentResult.FAILED, c.pay(id, false, 100));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus(id));
        assertEquals(1, c.getFailedAttempts(id));
        assertEquals(PaymentResult.FAILED, c.pay(id, false, 101));
        assertEquals(2, c.getFailedAttempts(id));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus(id));
        assertEquals(PaymentResult.LOCKED, c.pay(id, false, 102));
        assertEquals(Status.LOCKED, c.getStatus(id));
        assertEquals(3, c.getFailedAttempts(id));
        assertEquals(117L, c.getLockedUntil(id));
    }

    @Test void thirdFailureLocksAndLockedRecordOccupiesSeat() {
        CourseEnrollment c = course(1);
        c.register(p("P"), 10); lock(c, "P");
        assertEquals(RegistrationResult.WAITLISTED, c.register(p("Q"), 103));
        assertEquals(List.of("PAYMENT_REQUIRED:P:950:10", "PAYMENT_FAILED:P:1", "PAYMENT_FAILED:P:2", "PAYMENT_FAILED:P:3", "LOCKED:P:117", "WAITLISTED:Q"), c.getAuditLog());
    }

    @ParameterizedTest @CsvSource({"116,false", "116,true", "117,true", "118,true"})
    void lockTimeBoundaries(long now, boolean accepted) {
        CourseEnrollment c = course(1);
        c.register(p("P"), 10); lock(c, "P");
        int events = c.getAuditLog().size();
        assertEquals(Status.LOCKED, c.getStatus("P"));
        if (now < 117) {
            assertEquals(PaymentResult.LOCKED, c.pay("P", accepted, now));
            assertEquals(Status.LOCKED, c.getStatus("P"));
            assertEquals(3, c.getFailedAttempts("P"));
            assertEquals(events, c.getAuditLog().size());
        } else {
            assertEquals(PaymentResult.PAID, c.pay("P", accepted, now));
            assertEquals(Status.ENROLLED, c.getStatus("P"));
            assertEquals(0, c.getFailedAttempts("P"));
            assertEquals(List.of("UNLOCKED:P", "PAYMENT_ACCEPTED:P"), c.getAuditLog().subList(events, events + 2));
            assertEquals(117L, c.getLockedUntil("P")); // current implementation retains old timestamp
        }
    }

    @ParameterizedTest @ValueSource(longs = {117, 118})
    void failedPaymentAfterExpiryImmediatelyRelocks(long now) {
        CourseEnrollment c = course(1);
        c.register(p("P"), 10); lock(c, "P");
        int events = c.getAuditLog().size();
        assertEquals(PaymentResult.LOCKED, c.pay("P", false, now));
        assertEquals(Status.LOCKED, c.getStatus("P"));
        assertEquals(4, c.getFailedAttempts("P"));
        assertEquals(now + 15, c.getLockedUntil("P"));
        assertEquals(List.of("UNLOCKED:P", "PAYMENT_FAILED:P:4", "LOCKED:P:" + (now + 15)), c.getAuditLog().subList(events, events + 3));
    }

    @Test void nonPayableStatesDoNotMutate() {
        CourseEnrollment c = course(1);
        c.register(p("paid"), 10); c.pay("paid", true, 11);
        c.register(p("waiting"), 12);
        c.register(p("cancelled"), 12); c.cancel("cancelled");
        c.register(new Participant("rejected", 15, 0, false, true), 10);
        List<String> before = List.copyOf(c.getAuditLog());
        for (String id : new String[]{"missing", null, " paid ", "paid", "waiting", "cancelled", "rejected"}) {
            Status status = c.getStatus(id);
            assertEquals(PaymentResult.NOT_PAYABLE, c.pay(id, true, 20));
            assertEquals(PaymentResult.NOT_PAYABLE, c.pay(id, false, 20));
            assertEquals(status, c.getStatus(id));
        }
        assertEquals(before, c.getAuditLog());
        assertEquals(List.of("waiting"), c.getWaitlistSnapshot());
    }

    @Test void refundPromotesExactlyOneInFifoOrder() {
        CourseEnrollment c = course(1);
        c.register(p("A"), 10); c.pay("A", true, 11);
        c.register(p("B"), 12); c.register(p("C"), 13);
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        assertEquals(Status.CANCELLED, c.getStatus("A"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("B"));
        assertEquals(Status.WAITLISTED, c.getStatus("C"));
        assertEquals(List.of("C"), c.getWaitlistSnapshot());
        assertEquals(950L, c.getPayableAmount("B"));
        assertEquals(PaymentResult.PAID, c.pay("B", true, 14));
        assertEquals(CancelResult.REFUNDED, c.cancel("B"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("C"));
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        assertEquals(List.of("PAYMENT_REQUIRED:A:950:10", "PAYMENT_ACCEPTED:A", "WAITLISTED:B", "WAITLISTED:C", "REFUNDED:A", "PROMOTED:B", "PAYMENT_ACCEPTED:B", "REFUNDED:B", "PROMOTED:C"), c.getAuditLog());
    }

    @Test void cancelWaitingRemovesItWithoutPromotion() {
        CourseEnrollment c = course(1);
        c.register(p("A"), 10); c.pay("A", true, 11);
        c.register(p("B"), 12); c.register(p("C"), 13);
        assertEquals(CancelResult.CANCELLED, c.cancel("B"));
        assertEquals(Status.CANCELLED, c.getStatus("B"));
        assertEquals(List.of("C"), c.getWaitlistSnapshot());
        assertEquals(Status.WAITLISTED, c.getStatus("C"));
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("C"));
    }

    @Test void cancellingPendingDoesNotPromoteAndNewcomerCanBypassQueue() {
        CourseEnrollment c = course(1);
        c.register(p("A"), 10); c.register(p("B"), 11);
        assertEquals(CancelResult.CANCELLED, c.cancel("A"));
        assertEquals(Status.CANCELLED, c.getStatus("A"));
        assertEquals(Status.WAITLISTED, c.getStatus("B"));
        assertEquals(List.of("B"), c.getWaitlistSnapshot());
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p("C"), 12));
        assertEquals(Status.WAITLISTED, c.getStatus("B"));
        assertEquals(List.of("PAYMENT_REQUIRED:A:950:10", "WAITLISTED:B", "CANCELLED:A", "PAYMENT_REQUIRED:C:950:12"), c.getAuditLog());
    }

    @Test void refundWithEmptyQueueAndRepeatedCancel() {
        CourseEnrollment c = course(1);
        c.register(p("A"), 10); c.pay("A", true, 11);
        assertEquals(CancelResult.REFUNDED, c.cancel("A"));
        assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel("A"));
        assertEquals(950L, c.getPayableAmount("A"));
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p("B"), 12));
    }

    @Test void missingRejectedAndLockedCannotCancel() {
        CourseEnrollment c = course(1);
        c.register(p("L"), 10); lock(c, "L");
        c.register(new Participant("R", 15, 0, false, true), 10);
        List<String> before = List.copyOf(c.getAuditLog());
        for (String id : new String[]{"missing", null, "R", "L"}) {
            Status status = c.getStatus(id);
            assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel(id));
            assertEquals(status, c.getStatus(id));
        }
        assertEquals(before, c.getAuditLog());
    }

    @Test void unknownGettersAndImmutableCollections() {
        CourseEnrollment c = course(1);
        assertNull(c.getStatus("missing"));
        assertEquals(0, c.getFailedAttempts("missing"));
        assertEquals(0L, c.getLockedUntil("missing"));
        assertThrows(IllegalArgumentException.class, () -> c.getPayableAmount("missing"));
        c.register(p("A"), 10); c.register(p("B"), 11);
        List<String> snapshot = c.getWaitlistSnapshot();
        List<String> audit = c.getAuditLog();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add("X"));
        assertThrows(UnsupportedOperationException.class, () -> audit.add("X"));
        c.cancel("B");
        assertEquals(List.of("B"), snapshot); // snapshot is a copy
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        assertEquals("CANCELLED:B", audit.get(audit.size() - 1)); // audit is a live read-only view
    }
}
