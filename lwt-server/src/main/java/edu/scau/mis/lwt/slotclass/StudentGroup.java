package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 学员分组（migration_slot_class.sql / schema.sql）。 */
@Data
@TableName("student_group")
public class StudentGroup {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String description;
    private String status;
    private Long version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
