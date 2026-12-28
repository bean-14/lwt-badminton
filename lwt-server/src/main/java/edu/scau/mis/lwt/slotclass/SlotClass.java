package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** 结算生成的临时班（一个时段实例 × 一个学员分组）。分配教练后回填 coach_schedule_id。 */
@Data
@TableName("slot_class")
public class SlotClass {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long timeSlotId;
    private Long groupId;
    private Long venueId;
    private LocalDate scheduleDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private Long coachId;
    private Long coachScheduleId;
    private Integer memberCount;
    private LocalDateTime assignedAt;
    private String status;
    private Long version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
