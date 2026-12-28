package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface StudentGroupMapper extends BaseMapper<StudentGroup> {

    @Select("SELECT * FROM student_group WHERE id = #{id} FOR UPDATE")
    StudentGroup lockById(@Param("id") Long id);
}
