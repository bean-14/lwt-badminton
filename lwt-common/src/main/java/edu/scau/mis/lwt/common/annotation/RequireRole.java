package edu.scau.mis.lwt.common.annotation;

import java.lang.annotation.*;

/**
 * 接口角色鉴权注解
 * 标注在 Controller 类或方法上，指定允许访问的角色。
 * JwtInterceptor 会在请求进入时校验当前用户的 userType 是否匹配。
 *
 * 用法示例：
 *   @RequireRole("admin")            // 仅管理员
 *   @RequireRole({"student","coach"}) // 学生或教练
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireRole {
    String[] value();
}
