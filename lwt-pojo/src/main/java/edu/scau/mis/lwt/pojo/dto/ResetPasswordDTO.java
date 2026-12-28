package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 管理员重置用户密码请求参数
 */
@Data
public class ResetPasswordDTO implements Serializable {

    /** 新密码（明文，服务端 MD5 哈希后存储） */
    @NotBlank(message = "新密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度需为 6-32 个字符")
    private String password;
}
