package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 登录数据传输对象
 * 用于接收用户登录请求的参数
 */
@Data
public class LoginDTO implements Serializable {

    /**
     * 用户名（登录账号）
     */
    @NotBlank(message = "用户名不能为空")
    @Size(max = 50, message = "用户名长度不能超过 50 个字符")
    private String username;

    /**
     * 密码（明文，后端会进行加密验证）
     */
    @NotBlank(message = "密码不能为空")
    @Size(max = 100, message = "密码长度不合法")
    private String password;
}
