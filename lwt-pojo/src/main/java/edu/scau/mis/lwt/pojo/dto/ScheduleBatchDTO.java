package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 教练端“重复添加时段”请求：
 * 一个时段模板（场地 + 开始/结束时间）从起始日期起连续铺开一天 / 一周 / 一个月。
 * <ul>
 *   <li>range = day：仅起始日 1 天；</li>
 *   <li>range = week：起始日起连续 7 天（含起始日）；</li>
 *   <li>range = month：起始日起连续 30 天（含起始日）。</li>
 * </ul>
 */
@Data
public class ScheduleBatchDTO implements Serializable {

    /** 场地ID（模板场地） */
    @NotNull(message = "场地不能为空")
    private Long venueId;

    /** 起始日期（不能早于今天） */
    @NotNull(message = "起始日期不能为空")
    private LocalDate startDate;

    /** 开始时间（模板） */
    @NotNull(message = "开始时间不能为空")
    private LocalTime startTime;

    /** 结束时间（模板；必须晚于开始时间） */
    @NotNull(message = "结束时间不能为空")
    private LocalTime endTime;

    /** 重复范围：day / week / month */
    @NotBlank(message = "重复范围不能为空")
    private String range;
}
