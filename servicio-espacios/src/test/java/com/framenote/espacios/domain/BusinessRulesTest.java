package com.framenote.espacios.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.ForbiddenException;
import com.framenote.common.domain.Plan;
import com.framenote.common.domain.RuleViolationException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

class BusinessRulesTest {
    @Test
    void quotaConsidersUsedAndReservedBytes() {
        assertDoesNotThrow(() -> BusinessRules.validQuota(200, 0, 50, 250));
        assertThrows(RuleViolationException.class, () -> BusinessRules.validQuota(210, 0, 80, 250));
        assertThrows(RuleViolationException.class, () -> BusinessRules.validQuota(100, 100, 60, 250));
    }

    @Test
    void fileSizeDependsOnPlan() {
        long threeHundredMiB = 300L * 1024 * 1024;
        assertThrows(RuleViolationException.class, () -> BusinessRules.validFileSize(threeHundredMiB, Plan.FREE));
        assertDoesNotThrow(() -> BusinessRules.validFileSize(threeHundredMiB, Plan.PRO));
    }

    @Test
    void projectTransitionsCheckRoleAndVersion() {
        assertDoesNotThrow(() -> BusinessRules.validProjectTransition("EDITING", "IN_REVIEW", "EDITOR", true));
        assertThrows(RuleViolationException.class,
                () -> BusinessRules.validProjectTransition("EDITING", "IN_REVIEW", "EDITOR", false));
        assertThrows(ForbiddenException.class,
                () -> BusinessRules.validProjectTransition("IN_REVIEW", "APPROVED", "EDITOR", true));
        assertDoesNotThrow(() -> BusinessRules.validProjectTransition("APPROVED", "EDITING", "OWNER", true));
        assertThrows(ForbiddenException.class,
                () -> BusinessRules.validProjectTransition("APPROVED", "EDITING", "REVIEWER", true));
        assertThrows(RuleViolationException.class,
                () -> BusinessRules.validProjectTransition("DRAFT", "APPROVED", "OWNER", true));
    }

    @Test
    void paidPlanExtendsFromCurrentExpiry() {
        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        Workspace workspace = new Workspace();
        workspace.applyPlan(Plan.FREE, null);
        workspace.extendPlan(Plan.PRO, now);
        assertEquals(now.plus(30, ChronoUnit.DAYS), workspace.planExpiresAt);
        assertEquals(Plan.PRO.maxStorageBytes(), workspace.maxBytes);
        workspace.extendPlan(Plan.PRO, now.plus(10, ChronoUnit.DAYS));
        assertEquals(now.plus(60, ChronoUnit.DAYS), workspace.planExpiresAt);
        assertFalse(workspace.planExpired(now.plus(59, ChronoUnit.DAYS)));
        assertTrue(workspace.planExpired(now.plus(60, ChronoUnit.DAYS)));
    }

    @Test
    void approvalNeedsEveryNoteResolved() {
        assertDoesNotThrow(() -> BusinessRules.validApproval(0));
        RuleViolationException error = assertThrows(RuleViolationException.class, () -> BusinessRules.validApproval(3));
        assertTrue(error.getMessage().contains("3 observaciones"));
    }
}
