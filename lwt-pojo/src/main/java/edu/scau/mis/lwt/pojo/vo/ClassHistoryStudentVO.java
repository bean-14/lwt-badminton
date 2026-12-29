package edu.scau.mis.lwt.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 上课历史（按班课）中的学生条目。
 * matched：当前搜索关键词是否命中该学生（姓名/用户名）；用于前端高亮。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClassHistoryStudentVO implements Serializable {

    private Long studentId;
    private String studentName;
    private String username;
    private Boolean matched;
}
