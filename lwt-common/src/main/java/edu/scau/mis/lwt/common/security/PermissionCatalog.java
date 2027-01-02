package edu.scau.mis.lwt.common.security;

import java.util.List;
import java.util.Map;

/**
 * 静态角色权限目录（Phase A：三角色静态权限）。
 * <p>
 * 后端 /auth/info 下发 permissions 列表给前端做按钮级显示控制；
 * 同时 {@code @RequirePermission} 在拦截器里做接口级校验。
 * 若后续需要按用户/角色动态配置，可将本类替换为数据库 RBAC 表查询。
 */
public final class PermissionCatalog {

    public static final String NOTIFICATION_VIEW = "notification:view";
    public static final String PROFILE_VIEW = "profile:view";
    public static final String PROFILE_EDIT = "profile:edit";
    public static final String AVATAR_UPLOAD = "avatar:upload";
    /** 管理员导出上课统计 Excel 报表 */
    public static final String ADMIN_REPORT_EXPORT = "admin:report:export";
    /** 教练课后评语（查看待写/已写列表、撰写/修改/撤回） */
    public static final String COACH_COMMENT_MANAGE = "coach:comment:manage";
    /** 学生查看自己的课堂评语 */
    public static final String STUDENT_COMMENT_VIEW = "student:comment:view";

    private static final List<String> COMMON = List.of(
            NOTIFICATION_VIEW, PROFILE_VIEW, PROFILE_EDIT, AVATAR_UPLOAD);

    private static final Map<String, List<String>> ROLE_PERMISSIONS = Map.of(
            "student", List.of(
                    NOTIFICATION_VIEW, PROFILE_VIEW, PROFILE_EDIT, AVATAR_UPLOAD,
                    "student:schedule:view",
                    "student:coach:view",
                    "student:booking:view",
                    "student:booking:create",
                    "student:booking:cancel",
                    "student:booking:leave",
                    STUDENT_COMMENT_VIEW
            ),
            "coach", List.of(
                    NOTIFICATION_VIEW, PROFILE_VIEW, PROFILE_EDIT, AVATAR_UPLOAD,
                    "coach:venue:view",
                    "coach:schedule:view",
                    "coach:schedule:manage",
                    "coach:booking:view",
                    "coach:booking:confirm",
                    "coach:booking:reject",
                    "coach:leave:handle",
                    COACH_COMMENT_MANAGE
            ),
            "admin", List.of(
                    NOTIFICATION_VIEW, PROFILE_VIEW, PROFILE_EDIT, AVATAR_UPLOAD,
                    "admin:dashboard:view",
                    ADMIN_REPORT_EXPORT,
                    "admin:venue:view",
                    "admin:venue:manage",
                    "admin:user:view",
                    "admin:user:manage",
                    "admin:recharge",
                    "admin:notification:view"
            )
    );

    private PermissionCatalog() {
    }

    /** 角色的静态权限列表；未知角色返回空列表 */
    public static List<String> forRole(String role) {
        if (role == null) {
            return List.of();
        }
        return ROLE_PERMISSIONS.getOrDefault(role, List.of());
    }

    public static boolean has(String role, String permission) {
        return permission != null && forRole(role).contains(permission);
    }

    /** 通用权限列表（供文档/测试参考） */
    public static List<String> commonPermissions() {
        return COMMON;
    }
}
