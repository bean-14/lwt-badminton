package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 重复添加时段中某一天被跳过的原因（已有排课冲突 / 场地被占用 / 时段已过等）。
 */
@Data
public class ScheduleBatchSkippedVO implements Serializable {

    /** 被跳过的日期 */
    private LocalDate date;

    /** 跳过原因（来自排课校验的业务提示） */
    private String reason;
}
