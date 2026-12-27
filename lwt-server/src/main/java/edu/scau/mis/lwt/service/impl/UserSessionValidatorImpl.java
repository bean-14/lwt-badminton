package edu.scau.mis.lwt.service.impl;

import edu.scau.mis.lwt.common.security.UserSessionValidator;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 会话有效性校验实现：用户必须存在（未逻辑删除）、状态启用、角色与 token 一致。
 */
@Service
public class UserSessionValidatorImpl implements UserSessionValidator {

    @Autowired
    private SysUserMapper sysUserMapper;

    @Override
    public boolean isActive(Long userId, String userType) {
        if (userId == null || userType == null) {
            return false;
        }
        SysUser user = sysUserMapper.selectById(userId);
        return user != null
                && user.getStatus() != null
                && user.getStatus() == 1
                && userType.equals(user.getUserType());
    }
}
