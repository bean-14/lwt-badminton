package edu.scau.mis.lwt.pojo.dto;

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

    private String username;

    /** 明文密码，服务端加密后存储 */
    private String password;

    private String nickname;

    private String phone;

    /** student / coach / admin */
    private String userType;
}
