package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 学员对某个时段实例的意向报名；group_id 为报名时快照。 */
@Data
@TableName("slot_signup")
public class SlotSignup {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long timeSlotId;
    private Long studentId;
    private Long groupId;
    private Long classId;
    private String status;
    private String excludedReason;
    private LocalDateTime cancelledAt;
    private Long version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
