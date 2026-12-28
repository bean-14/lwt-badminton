package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SlotSignupMapper extends BaseMapper<SlotSignup> {

    @Select("SELECT * FROM slot_signup WHERE id = #{id} FOR UPDATE")
    SlotSignup lockById(@Param("id") Long id);
}
