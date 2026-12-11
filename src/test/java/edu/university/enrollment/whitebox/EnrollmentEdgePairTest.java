package edu.university.enrollment.whitebox;

import edu.university.enrollment.CourseEnrollment;
import edu.university.enrollment.CourseEnrollment.RegistrationResult;
import edu.university.enrollment.CourseEnrollment.Status;
import edu.university.enrollment.Participant;
import edu.university.enrollment.ScholarshipParticipant;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Ten minimum Entry-to-Exit paths of validateParticipant (lines 77-89). */
class EnrollmentEdgePairTest {
    private static CourseEnrollment course() {
        return new CourseEnrollment(1, 1000, true);
    }

    private static void rejected(Participant p, String reason) {
        CourseEnrollment c = course();
        String id = p.getId();
        assertEquals(RegistrationResult.REJECTED, c.register(p, 0));
        assertEquals(Status.REJECTED, c.getStatus(id));
        assertEquals(0L, c.getPayableAmount(id));
        assertEquals(List.of("REJECTED:" + id + ":" + reason), c.getAuditLog());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    private static void accepted(Participant p, long amount) {
        CourseEnrollment c = course();
        String id = p.getId();
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, 0));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus(id));
        assertEquals(amount, c.getPayableAmount(id));
        assertEquals(List.of("PAYMENT_REQUIRED:" + id + ":" + amount + ":0"), c.getAuditLog());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    // P01: 1,2,3,18 | TR01,03
    @Test void p01BlankId() {
        rejected(new Participant("", 25, 0, false, true), "EMPTY_ID");
    }

    // P02: 1,2,4,6,18 | TR02,05,08
    @Test void p02AgeBelowMinimum() {
        rejected(new Participant("P", 15, 0, false, true), "AGE_OUT_OF_RANGE");
    }

    // P03: 1,2,4,5,6,18 | TR02,04,06,09
    @Test void p03AgeAboveMaximum() {
        rejected(new Participant("P", 101, 0, false, true), "AGE_OUT_OF_RANGE");
    }

    // P04: 1,2,4,5,7,8,18 | TR02,04,07,10,12
    @Test void p04Blacklisted() {
        rejected(new Participant("P", 25, 0, true, true), "BLACKLISTED");
    }

    // P05: 1,2,4,5,7,9,10,18 | TR02,04,07,11,13,15
    @Test void p05NegativeHistory() {
        rejected(new Participant("P", 25, -1, false, true), "INVALID_HISTORY");
    }

    // P06: 1,2,4,5,7,9,11,12,18 | TR02,04,07,11,14,16,18
    @Test void p06MissingPrerequisite() {
        rejected(new Participant("P", 25, 0, false, false), "PREREQUISITE");
    }

    // P07: 1,2,4,5,7,9,11,13,17,18 | TR02,04,07,11,14,17,20,23
    @Test void p07ValidRegular() {
        accepted(new Participant("P", 25, 0, false, true), 950L);
    }

    // P08: 1,2,4,5,7,9,11,13,14,16,18 | TR02,04,07,11,14,17,19,22,26
    @Test void p08NegativeScholarship() {
        rejected(new ScholarshipParticipant("P", 25, 0, false, true, -1, false),
                "INVALID_SCHOLARSHIP");
    }

    // P09: 1,2,4,5,7,9,11,13,14,15,16,18 | TR02,04,07,11,14,17,19,21,24,27
    @Test void p09ScholarshipAboveMaximum() {
        rejected(new ScholarshipParticipant("P", 25, 0, false, true, 101, false),
                "INVALID_SCHOLARSHIP");
    }

    // P10: 1,2,4,5,7,9,11,13,14,15,17,18 | TR02,04,07,11,14,17,19,21,25,28
    @Test void p10ValidScholarship() {
        accepted(new ScholarshipParticipant("P", 25, 0, false, true, 50, false), 500L);
    }
}
