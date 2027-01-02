package edu.scau.mis.lwt.common.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionCatalogTest {

    @Test
    void rolePermissionsAreStaticAndSeparated() {
        List<String> student = PermissionCatalog.forRole("student");
        List<String> coach = PermissionCatalog.forRole("coach");
        List<String> admin = PermissionCatalog.forRole("admin");

        assertTrue(student.contains("student:booking:create"));
        assertFalse(student.contains("admin:user:manage"));
        assertTrue(coach.contains("coach:booking:confirm"));
        assertFalse(coach.contains("student:booking:create"));
        assertTrue(admin.contains("admin:user:manage"));
        assertTrue(admin.contains("admin:recharge"));
        assertTrue(admin.contains(PermissionCatalog.ADMIN_REPORT_EXPORT));
        assertTrue(admin.contains("avatar:upload"));
        assertTrue(coach.contains("notification:view"));
        assertTrue(student.contains("notification:view"));
        assertFalse(admin.contains("coach:booking:confirm"));
        assertFalse(student.contains(PermissionCatalog.ADMIN_REPORT_EXPORT));
        assertFalse(coach.contains(PermissionCatalog.ADMIN_REPORT_EXPORT));
        assertTrue(coach.contains(PermissionCatalog.COACH_COMMENT_MANAGE));
        assertTrue(student.contains(PermissionCatalog.STUDENT_COMMENT_VIEW));
        assertFalse(student.contains(PermissionCatalog.COACH_COMMENT_MANAGE));
        assertFalse(admin.contains(PermissionCatalog.COACH_COMMENT_MANAGE));
        assertFalse(coach.contains(PermissionCatalog.STUDENT_COMMENT_VIEW));

        assertEquals(0, PermissionCatalog.forRole("unknown").size());
        assertEquals(0, PermissionCatalog.forRole(null).size());
    }

    @Test
    void hasChecksPermissionCode() {
        assertTrue(PermissionCatalog.has("student", "student:booking:leave"));
        assertFalse(PermissionCatalog.has("student", "admin:user:manage"));
        assertFalse(PermissionCatalog.has("student", null));
        assertFalse(PermissionCatalog.has(null, "notification:view"));
    }
}
