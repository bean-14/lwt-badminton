package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 模板时间档。WEEKLY 用 day_of_week（1=周一 … 7=周日）；
 * ONCE 用 occurrence_date。两种形态二选一。
 */
@Data
@TableName("time_slot_template_day")
public class TimeSlotTemplateDay {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long templateId;
    private Integer dayOfWeek;
    private LocalDate occurrenceDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private LocalDateTime createTime;
}
