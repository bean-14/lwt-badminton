package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 管理员新增/更新场地请求参数（字段白名单，避免直接绑定 Venue 实体）
 */
@Data
public class VenueDTO implements Serializable {

    /** 更新时必填；新增时忽略 */
    private Long id;

    @NotBlank(message = "场地名称不能为空")
    @Size(max = 100, message = "场地名称不能超过 100 个字符")
    private String name;

    @Size(max = 255, message = "场地位置不能超过 255 个字符")
    private String location;
}
