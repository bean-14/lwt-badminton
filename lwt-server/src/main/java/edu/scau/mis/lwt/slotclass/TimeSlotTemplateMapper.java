package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TimeSlotTemplateMapper extends BaseMapper<TimeSlotTemplate> {

    @Select("SELECT * FROM time_slot_template WHERE id = #{id} FOR UPDATE")
    TimeSlotTemplate lockById(@Param("id") Long id);
}
