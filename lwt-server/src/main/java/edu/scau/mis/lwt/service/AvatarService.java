package edu.scau.mis.lwt.service;

import org.springframework.web.multipart.MultipartFile;

/**
 * 用户头像服务（Phase A）：服务端/OSS 存储，跨设备同步。
 */
public interface AvatarService {

    /**
     * 上传/替换当前用户头像
     * @return 可公开访问的头像 URL（OSS 或 /uploads/...）
     */
    String upload(Long userId, MultipartFile file);

    /**
     * 删除当前用户头像（清空 avatar_url 并删除存储对象）
     */
    void delete(Long userId);
}
