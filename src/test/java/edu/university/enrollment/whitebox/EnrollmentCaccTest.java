package edu.university.enrollment.whitebox;

import edu.university.enrollment.CourseEnrollment;
import edu.university.enrollment.Participant;
import edu.university.enrollment.ScholarshipParticipant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** CACC (also RACC) for A && B && (C || D), lines 95-97. */
class EnrollmentCaccTest {
    private static CourseEnrollment course() {
        return new CourseEnrollment(1, 1000, false);
    }

    private static Participant c01() { return new Participant("C01", 25, 1, false, true); }
    private static Participant c02() { return new Participant("C02", 25, 0, false, true); }
    private static Participant c03() { return new Participant("C03", 25, 1, false, false); }
    private static Participant c04() { return new Participant("C04", 31, 1, false, true); }
    private static Participant c05() {
        return new ScholarshipParticipant("C05", 31, 1, false, true, 0, false);
    }

    // A: C01=(1,1,1,0), P=1; C02=(0,1,1,0), P=0.
    // History changes the regular base discount too: 15% vs 5%.
    // Check absolute amounts AND the additional loyalty discount relative to
    // the independently specified pre-loyalty prices, not just their difference.
    @Test void majorClauseA_history() {
        CourseEnrollment c = course();
        long withHistory = c.calculatePayableAmount(c01());
        long withoutHistory = c.calculatePayableAmount(c02());
        assertEquals(750L, withHistory);
        assertEquals(950L, withoutHistory);
        assertEquals(100L, 850L - withHistory);
        assertEquals(0L, 950L - withoutHistory);
    }

    // B: C01=(1,1,1,0), P=1; C03=(1,0,1,0), P=0.
    @Test void majorClauseB_placementTest() {
        CourseEnrollment c = course();
        assertEquals(750L, c.calculatePayableAmount(c01()));
        assertEquals(850L, c.calculatePayableAmount(c03()));
    }

    // C: C01=(1,1,1,0), P=1; C04=(1,1,0,0), P=0.
    @Test void majorClauseC_age() {
        CourseEnrollment c = course();
        assertEquals(750L, c.calculatePayableAmount(c01()));
        assertEquals(850L, c.calculatePayableAmount(c04()));
    }

    // D: C04=(1,1,0,0), P=0; C05=(1,1,0,1), P=1.
    // Scholarship is 0%, so it cannot change the base 15% or mask loyalty.
    @Test void majorClauseD_scholarshipType() {
        CourseEnrollment c = course();
        assertEquals(850L, c.calculatePayableAmount(c04()));
        assertEquals(750L, c.calculatePayableAmount(c05()));
    }
}
