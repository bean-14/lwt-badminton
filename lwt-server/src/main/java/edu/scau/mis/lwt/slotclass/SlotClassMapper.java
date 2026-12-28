package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SlotClassMapper extends BaseMapper<SlotClass> {

    @Select("SELECT * FROM slot_class WHERE id = #{id} FOR UPDATE")
    SlotClass lockById(@Param("id") Long id);
}
