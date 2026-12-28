package edu.scau.mis.lwt.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.scau.mis.lwt.pojo.dto.AdminUserDTO;
import edu.scau.mis.lwt.pojo.dto.LoginDTO;
import edu.scau.mis.lwt.pojo.dto.RechargeDTO;
import edu.scau.mis.lwt.pojo.dto.RegisterDTO;
import edu.scau.mis.lwt.pojo.entity.SysUser;

import java.util.List;
import java.util.Map;

/**
 * 用户服务接口
 * 定义用户相关的业务逻辑方法
 * 继承MyBatis-Plus的IService，获得基础CRUD能力
 */
public interface SysUserService extends IService<SysUser> {

    /**
     * 用户登录
     * @param loginDTO 登录信息（用户名、密码）
     * @return 包含JWT令牌和用户信息的Map
     */
    Map<String, Object> login(LoginDTO loginDTO);

    /**
     * 用户注册
     * @param registerDTO 注册信息（用户名、密码、用户类型等）
     */
    void register(RegisterDTO registerDTO);

    /**
     * 管理员创建用户（学生 / 教练 / 管理员）
     * 统一走密码哈希与参数校验，修复“明文入库导致新用户无法登录”。
     */
    void createUser(AdminUserDTO adminUserDTO);

    /**
     * 启用/禁用用户（管理员）
     * @param operatorId 当前管理员ID（不能禁用自己/最后一个管理员）
     */
    void updateUserStatus(Long operatorId, Long userId, boolean enable);

    /**
     * 修改用户角色（管理员）
     * @param operatorId 当前管理员ID（不能改自己的角色/最后一个管理员的角色）
     */
    void updateUserRole(Long operatorId, Long userId, String userType);

    /**
     * 重置用户密码（管理员）；重置后该用户旧 token 立即失效
     */
    void resetPassword(Long userId, String newPassword);

    /**
     * 退出登录：吊销当前用户的服务端会话令牌并清除在线标记
     */
    void logout(Long userId);

    /**
     * 获取用户信息
     * @param userId 用户ID
     * @return 用户实体对象
     */
    SysUser getUserInfo(Long userId);

    /**
     * 为学生充值课时
     * @param rechargeDTO 充值信息（学生ID、充值课时数）
     */
    void recharge(RechargeDTO rechargeDTO);

    /**
     * 获取所有教练列表
     * @return 教练用户列表
     */
    List<SysUser> getCoaches();

    /**
     * 获取所有学生列表
     * @return 学生用户列表
     */
    List<SysUser> getStudents();
}
