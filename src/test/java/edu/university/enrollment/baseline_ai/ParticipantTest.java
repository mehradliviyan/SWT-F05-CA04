package edu.university.enrollment.baseline_ai;

import edu.university.enrollment.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class ParticipantTest {
    @Test void constructorTrimsIdAndStoresFields() {
        Participant p = new Participant("  P1  ", 24, 2, true, false);
        assertAll(() -> assertEquals("P1", p.getId()),
                  () -> assertEquals(24, p.getAge()),
                  () -> assertEquals(2, p.getCompletedCourses()),
                  () -> assertTrue(p.isBlacklisted()),
                  () -> assertFalse(p.hasPassedPlacementTest()));
    }

    @Test void nullIdThrows() {
        assertThrows(NullPointerException.class,
                () -> new Participant(null, 20, 0, false, true));
    }

    @Test void constructorDoesNotValidateAgeHistoryOrBlankId() {
        Participant p = new Participant("  ", 15, -1, false, true);
        assertAll(() -> assertEquals("", p.getId()),
                  () -> assertEquals(15, p.getAge()),
                  () -> assertEquals(-1, p.getCompletedCourses()));
    }

    @ParameterizedTest
    @CsvSource({"-1,5", "0,5", "1,15", "2,15"})
    void maximumDiscountDependsOnHistory(int completed, int expected) {
        assertEquals(expected, new Participant("P", 20, completed, false, true)
                .getMaximumDiscountPercent());
    }

    @ParameterizedTest
    @CsvSource({"false,false,true", "false,true,true", "true,false,false", "true,true,true"})
    void prerequisiteTruthTable(boolean advanced, boolean passed, boolean expected) {
        assertEquals(expected, new Participant("P", 20, 0, false, passed)
                .satisfiesCoursePrerequisite(advanced));
    }
}
