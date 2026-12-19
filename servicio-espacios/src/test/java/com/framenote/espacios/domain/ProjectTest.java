package com.framenote.espacios.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.RuleViolationException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ProjectTest {
    private final LocalDate today = LocalDate.parse("2026-12-17");

    @Test
    void detailsAreValidatedAndCleaned() {
        Project project = new Project();
        project.describe("  Spot navideño ", " ", "  Corte final  ", today.plusDays(5), today);
        assertEquals("Spot navideño", project.name);
        assertNull(project.client, "un cliente en blanco queda vacío");
        assertEquals("Corte final", project.description);
        assertThrows(RuleViolationException.class, () -> project.describe("Spot", null, "x".repeat(1001), null, today));
    }

    @Test
    void dueDateCannotMoveToThePastButAnOldOneCanStay() {
        Project project = new Project();
        assertThrows(RuleViolationException.class, () -> project.describe("Spot", null, null, today.minusDays(1), today));
        project.describe("Spot", null, null, today, today);
        // Al día siguiente se puede editar el resto sin cambiar la fecha ya vencida.
        LocalDate tomorrow = today.plusDays(1);
        assertDoesNotThrow(() -> project.describe("Spot v2", null, null, today, tomorrow));
    }

    @Test
    void overdueOnlyWhileNotApproved() {
        Project project = new Project();
        project.describe("Spot", null, null, today, today);
        project.status = "IN_REVIEW";
        assertFalse(project.overdue(today));
        assertTrue(project.overdue(today.plusDays(1)));
        project.status = "APPROVED";
        assertFalse(project.overdue(today.plusDays(1)));
    }
}
