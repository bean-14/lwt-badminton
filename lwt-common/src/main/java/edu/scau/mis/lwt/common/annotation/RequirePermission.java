package edu.scau.mis.lwt.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口级权限校验（静态角色权限，见 PermissionCatalog）。
 * 可标注在 Controller 类或方法上；需要当前登录用户拥有对应权限码。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    /** 权限码，如 admin:user:manage */
    String value();
}
