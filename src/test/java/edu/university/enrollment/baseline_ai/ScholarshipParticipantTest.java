package edu.university.enrollment.baseline_ai;

import edu.university.enrollment.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class ScholarshipParticipantTest {
    @Test void inheritedAndScholarshipFieldsAreStored() {
        ScholarshipParticipant p = new ScholarshipParticipant(" S ", 31, 2, true, false, 40, true);
        assertAll(() -> assertEquals("S", p.getId()),
                  () -> assertEquals(31, p.getAge()),
                  () -> assertEquals(2, p.getCompletedCourses()),
                  () -> assertTrue(p.isBlacklisted()),
                  () -> assertFalse(p.hasPassedPlacementTest()),
                  () -> assertEquals(40, p.getScholarshipPercent()),
                  () -> assertTrue(p.hasPrerequisiteWaiver()));
    }

    @Test void constructorDoesNotValidateScholarshipPercent() {
        assertEquals(-1, new ScholarshipParticipant("S", 20, 0, false, true, -1, false)
                .getScholarshipPercent());
        assertEquals(101, new ScholarshipParticipant("S", 20, 0, false, true, 101, false)
                .getScholarshipPercent());
    }

    @Test void nullIdThrowsThroughSuperConstructor() {
        assertThrows(NullPointerException.class,
                () -> new ScholarshipParticipant(null, 20, 0, false, true, 50, false));
    }

    @ParameterizedTest
    @CsvSource({"0,0,5", "0,4,5", "0,5,5", "0,6,6", "1,14,15", "1,15,15", "1,16,16",
                "1,100,100", "1,101,101", "0,-1,5"})
    void discountIsMaximumOfRegularAndScholarship(int completed, int percent, int expected) {
        Participant p = new ScholarshipParticipant("S", 20, completed, false, true, percent, false);
        assertEquals(expected, p.getMaximumDiscountPercent());
    }

    @ParameterizedTest
    @CsvSource({"false,false,false,true", "false,false,true,true", "false,true,false,true", "false,true,true,true",
                "true,false,false,false", "true,false,true,true", "true,true,false,true", "true,true,true,true"})
    void prerequisiteTruthTable(boolean advanced, boolean passed, boolean waiver, boolean expected) {
        Participant p = new ScholarshipParticipant("S", 20, 0, false, passed, 40, waiver);
        assertEquals(expected, p.satisfiesCoursePrerequisite(advanced));
    }
}
