package edu.university.enrollment.mutation;

import edu.university.enrollment.ScholarshipParticipant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

class EnrollmentMutationTest {

    // M4: BooleanTrueReturnValsMutator
    // ScholarshipParticipant.java:17

    @Test
    void prerequisiteWaiverMustReturnFalseWhenDisabled() {

        ScholarshipParticipant p =
                new ScholarshipParticipant(
                        "M4", 25, 0, false, true, 40, false
                );

        assertFalse(p.hasPrerequisiteWaiver());
    }
}