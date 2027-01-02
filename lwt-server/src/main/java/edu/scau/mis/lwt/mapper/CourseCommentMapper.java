package edu.scau.mis.lwt.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.scau.mis.lwt.pojo.entity.CourseComment;
import org.apache.ibatis.annotations.Mapper;

/**
 * 教练课后评语数据访问层（course_comment）。
 */
@Mapper
public interface CourseCommentMapper extends BaseMapper<CourseComment> {
}
