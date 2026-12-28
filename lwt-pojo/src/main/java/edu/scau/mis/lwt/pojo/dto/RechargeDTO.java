package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 课时充值数据传输对象
 * 用于管理员为学生充值课时的请求参数
 */
@Data
public class RechargeDTO implements Serializable {

    /**
     * 学生用户ID（需要充值的用户）
     */
    @NotNull(message = "用户ID不能为空")
    private Long userId;

    /**
     * 充值课时数（正整数）
     */
    @NotNull(message = "充值课时不能为空")
    @Min(value = 1, message = "充值课时必须为 1-999 的正整数")
    @Max(value = 999, message = "充值课时必须为 1-999 的正整数")
    private Integer hours;
}
