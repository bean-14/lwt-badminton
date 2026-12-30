package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 教练端“重复添加时段”结果：
 * 逐日按单条排课同样规则校验；可添加的日期直接创建，冲突/已过期的日期跳过并返回原因（部分成功）。
 */
@Data
public class ScheduleBatchResultVO implements Serializable {

    /** 重复范围：day / week / month */
    private String range;

    /** 计划天数：1 / 7 / 30 */
    private Integer days;

    /** 起始日期 */
    private LocalDate startDate;

    /** 结束日期（含；= startDate + days - 1） */
    private LocalDate endDate;

    /** 模板开始 / 结束时间 */
    private LocalTime startTime;
    private LocalTime endTime;

    /** 模板场地 */
    private Long venueId;
    private String venueName;

    /** 计划添加数量（= days） */
    private Integer requested;

    /** 实际新增数量 */
    private Integer created;

    /** 跳过数量 */
    private Integer skipped;

    /** 新增成功的日期（升序） */
    private List<LocalDate> createdDates;

    /** 跳过明细：日期 + 原因（升序） */
    private List<ScheduleBatchSkippedVO> skippedDetails;
}
