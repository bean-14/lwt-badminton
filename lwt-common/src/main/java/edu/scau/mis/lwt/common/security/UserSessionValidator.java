package edu.scau.mis.lwt.common.security;

/**
 * 会话有效性扩展校验（由业务模块实现，common 不反向依赖 server）。
 * <p>
 * 除 JWT 签名/过期与 Redis 会话比对外，再校验用户当前是否启用、角色是否仍与 token 一致。
 * 这样管理员在数据库禁用账号或调整角色后，旧 token 会立即失效。
 */
public interface UserSessionValidator {

    /**
     * @param userId   token 中的用户 ID
     * @param userType token 中的角色
     * @return 用户存在、未删除、状态启用且角色一致时返回 true
     */
    boolean isActive(Long userId, String userType);
}
