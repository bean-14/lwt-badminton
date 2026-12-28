package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TimeSlotMapper extends BaseMapper<TimeSlot> {

    @Select("SELECT * FROM time_slot WHERE id = #{id} FOR UPDATE")
    TimeSlot lockById(@Param("id") Long id);

    @Select("SELECT * FROM time_slot WHERE status = 'OPEN' AND signup_deadline <= #{now} ORDER BY id LIMIT 100")
    List<TimeSlot> selectDue(@Param("now") LocalDateTime now);
}
