package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 可报名的时段实例。时间为 Asia/Shanghai 本地时间（与老项目的 coach_schedule / booking 一致），
 * 不使用新重构版的 UTC Instant，避免和老数据时间口径混用。
 */
@Data
@TableName("time_slot")
public class TimeSlot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long templateId;
    private String title;
    private Long venueId;
    private LocalDate scheduleDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private LocalDateTime signupDeadline;
    private Integer minGroupSize;
    private String status;
    private Long version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
