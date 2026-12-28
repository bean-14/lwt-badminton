package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 时段模板：WEEKLY 每周重复 / ONCE 单次。 */
@Data
@TableName("time_slot_template")
public class TimeSlotTemplate {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private Long venueId;
    private String recurrence;
    private LocalDate activeFrom;
    private LocalDate activeUntil;
    private Integer signupCutoffHours;
    private Integer minGroupSize;
    private String status;
    private Long version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
