package edu.scau.mis.lwt.pojo.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 管理员重置用户密码请求参数
 */
@Data
public class ResetPasswordDTO implements Serializable {

    /** 新密码（明文，服务端 MD5 哈希后存储） */
    private String password;
}
