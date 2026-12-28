package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 管理员新增用户请求参数
 * <p>
 * 只暴露允许客户端提交的字段，避免直接绑定 SysUser 实体造成
 * 课时、状态、删除标记等敏感字段被客户端任意赋值。
 */
@Data
public class AdminUserDTO implements Serializable {

    @NotBlank(message = "用户名不能为空")
    @Size(min = 3, max = 50, message = "用户名长度需为 3-50 个字符")
    @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "用户名只能包含字母、数字、下划线")
    private String username;

    /** 明文密码，服务端加密后存储 */
    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度需为 6-32 个字符")
    private String password;

    @Size(max = 50, message = "昵称长度不能超过 50 个字符")
    private String nickname;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    /** student / coach / admin */
    @NotBlank(message = "用户类型不能为空")
    private String userType;
}
