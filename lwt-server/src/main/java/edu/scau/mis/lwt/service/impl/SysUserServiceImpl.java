package edu.scau.mis.lwt.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.exception.ErrorCode;
import edu.scau.mis.lwt.common.security.PermissionCatalog;
import edu.scau.mis.lwt.common.utils.JwtUtils;
import edu.scau.mis.lwt.mapper.RechargeRecordMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.pojo.dto.AdminUserDTO;
import edu.scau.mis.lwt.pojo.dto.LoginDTO;
import edu.scau.mis.lwt.pojo.dto.RechargeDTO;
import edu.scau.mis.lwt.pojo.dto.RegisterDTO;
import edu.scau.mis.lwt.pojo.entity.RechargeRecord;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.service.SysUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    /** 与 JwtInterceptor 中的会话 key 保持一致 */
    private static final String USER_TOKEN_PREFIX = "user:token:";
    private static final String USER_ONLINE_PREFIX = "user_online:";
    /** 在线 WS 会话集合（多标签页在线计数） */
    private static final String WS_SESSIONS_PREFIX = "user_ws_sessions:";
    private static final String LOGIN_FAIL_PREFIX = "login:fail:";
    private static final String LOGIN_LOCK_PREFIX = "login:lock:";
    /** 连续失败 5 次锁定 15 分钟（防暴力破解 / 撞库） */
    private static final int MAX_LOGIN_FAILURES = 5;
    private static final int LOGIN_FAIL_WINDOW_MINUTES = 10;
    private static final int LOGIN_LOCK_MINUTES = 15;
    /** 登录令牌有效期（小时），与 jwt.expiration / 前端 Web 登录有效期保持一致（24h） */
    private static final int TOKEN_TTL_HOURS = 24;

    /** 新口令统一使用 BCrypt（带盐、慢哈希）；旧数据的 MD5 在登录成功时自动升级为 BCrypt */
    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();

    /** 允许自助注册的角色：管理员只能由初始化数据或后台创建 */
    private static final Set<String> SELF_REGISTER_ROLES = Set.of("student", "coach");
    private static final Set<String> ADMIN_CREATED_ROLES = Set.of("student", "coach", "admin");

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private RechargeRecordMapper rechargeRecordMapper;

    @Autowired
    private JwtUtils jwtUtils;

    private String hashPassword(String rawPassword) {
        return PASSWORD_ENCODER.encode(rawPassword);
    }

    /** 兼容旧 MD5 口令与新 BCrypt 口令的校验 */
    private boolean matchesPassword(String rawPassword, String storedPassword) {
        if (rawPassword == null || storedPassword == null) {
            return false;
        }
        if (isBcrypt(storedPassword)) {
            try {
                return PASSWORD_ENCODER.matches(rawPassword, storedPassword);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        // 旧版 MD5（UTF-8）；仅用于兼容历史账号，成功后会在 login 中升级为 BCrypt
        String md5 = DigestUtils.md5DigestAsHex(rawPassword.getBytes(StandardCharsets.UTF_8));
        return md5.equalsIgnoreCase(storedPassword);
    }

    private boolean isBcrypt(String storedPassword) {
        return storedPassword != null
                && (storedPassword.startsWith("$2a$") || storedPassword.startsWith("$2b$") || storedPassword.startsWith("$2y$"));
    }

    private void recordLoginFailure(String username) {
        String failKey = LOGIN_FAIL_PREFIX + username;
        Long count = stringRedisTemplate.opsForValue().increment(failKey);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(failKey, LOGIN_FAIL_WINDOW_MINUTES, TimeUnit.MINUTES);
        }
        if (count != null && count >= MAX_LOGIN_FAILURES) {
            stringRedisTemplate.opsForValue().set(LOGIN_LOCK_PREFIX + username, "1", LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
            stringRedisTemplate.delete(failKey);
        }
    }

    @Override
    public Map<String, Object> login(LoginDTO loginDTO) {
        if (loginDTO == null || !StringUtils.hasText(loginDTO.getUsername())
                || !StringUtils.hasText(loginDTO.getPassword())) {
            throw new BusinessException(400, "用户名和密码不能为空");
        }
        String username = loginDTO.getUsername().trim();
        // 登录限流：连续失败达到阈值后短时锁定，阻止暴力破解
        Long lockTtl = stringRedisTemplate.getExpire(LOGIN_LOCK_PREFIX + username, TimeUnit.SECONDS);
        if (lockTtl != null && lockTtl > 0) {
            long minutes = Math.max(1, (lockTtl + 59) / 60);
            throw new BusinessException(429, "登录失败次数过多，请 " + minutes + " 分钟后再试");
        }
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUsername, username);
        SysUser user = getOne(wrapper);

        // 用户不存在与密码错误返回完全一致的错误，避免用户名枚举
        if (user == null || !matchesPassword(loginDTO.getPassword(), user.getPassword())) {
            recordLoginFailure(username);
            throw new BusinessException(ErrorCode.PASSWORD_ERROR);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BusinessException(403, "账号已被禁用，请联系管理员");
        }
        // 旧 MD5 账号首次成功登录后自动升级为 BCrypt
        if (!isBcrypt(user.getPassword())) {
            update(new LambdaUpdateWrapper<SysUser>()
                    .eq(SysUser::getId, user.getId())
                    .set(SysUser::getPassword, hashPassword(loginDTO.getPassword())));
        }
        stringRedisTemplate.delete(LOGIN_FAIL_PREFIX + username);
        stringRedisTemplate.delete(LOGIN_LOCK_PREFIX + username);

        String token = jwtUtils.generateToken(user.getId(), user.getUsername(), user.getUserType());
        stringRedisTemplate.opsForValue().set(USER_TOKEN_PREFIX + user.getId(), token, TOKEN_TTL_HOURS, TimeUnit.HOURS);

        return Map.of(
                "token", token,
                "userId", user.getId(),
                "userType", user.getUserType(),
                "permissions", PermissionCatalog.forRole(user.getUserType()));
    }

    @Override
    @Transactional
    public void register(RegisterDTO registerDTO) {
        if (registerDTO == null) {
            throw new BusinessException(400, "注册信息不能为空");
        }
        String username = registerDTO.getUsername() == null ? null : registerDTO.getUsername().trim();
        String password = registerDTO.getPassword();
        if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
            throw new BusinessException(400, "用户名和密码不能为空");
        }
        if (username.length() < 3 || username.length() > 50) {
            throw new BusinessException(400, "用户名长度需为 3-50 个字符");
        }
        if (password.length() < 6 || password.length() > 32) {
            throw new BusinessException(400, "密码长度需为 6-32 个字符");
        }

        // 自助注册只允许 student / coach，禁止注册管理员
        String userType = registerDTO.getUserType();
        if (!StringUtils.hasText(userType) || !SELF_REGISTER_ROLES.contains(userType)) {
            throw new BusinessException(400, "仅支持注册学生或教练账号");
        }

        if (usernameExists(username)) {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXIST);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(hashPassword(password));
        user.setNickname(StringUtils.hasText(registerDTO.getNickname()) ? registerDTO.getNickname().trim() : username);
        user.setPhone(registerDTO.getPhone());
        user.setUserType(userType);
        user.setRemainingHours(0);
        user.setStatus(1);
        save(user);
    }

    @Override
    @Transactional
    public void createUser(AdminUserDTO dto) {
        if (dto == null) {
            throw new BusinessException(400, "用户信息不能为空");
        }
        String username = dto.getUsername() == null ? null : dto.getUsername().trim();
        String password = dto.getPassword();
        if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
            throw new BusinessException(400, "用户名和密码不能为空");
        }
        if (username.length() < 3 || username.length() > 50) {
            throw new BusinessException(400, "用户名长度需为 3-50 个字符");
        }
        if (password.length() < 6 || password.length() > 32) {
            throw new BusinessException(400, "密码长度需为 6-32 个字符");
        }
        String userType = dto.getUserType();
        if (!StringUtils.hasText(userType) || !ADMIN_CREATED_ROLES.contains(userType)) {
            throw new BusinessException(400, "userType 仅支持 student / coach / admin");
        }
        if (usernameExists(username)) {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXIST);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        // 与登录逻辑保持一致：MD5 哈希后存储，修复原来明文入库导致无法登录的问题
        user.setPassword(hashPassword(password));
        user.setNickname(StringUtils.hasText(dto.getNickname()) ? dto.getNickname().trim() : username);
        user.setPhone(dto.getPhone());
        user.setUserType(userType);
        user.setRemainingHours(0);
        user.setStatus(1);
        save(user);
    }

    private boolean usernameExists(String username) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUsername, username);
        return count(wrapper) > 0;
    }

    private long countActiveAdmins() {
        return count(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUserType, "admin")
                .eq(SysUser::getStatus, 1));
    }

    @Override
    @Transactional
    public void updateUserStatus(Long operatorId, Long userId, boolean enable) {
        SysUser user = getById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        if (!enable) {
            if (userId.equals(operatorId)) {
                throw new BusinessException(400, "不能禁用当前登录账号");
            }
            if ("admin".equals(user.getUserType())
                    && user.getStatus() != null && user.getStatus() == 1
                    && countActiveAdmins() <= 1) {
                throw new BusinessException(400, "不能禁用最后一个管理员");
            }
        }
        update(new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getStatus, enable ? 1 : 0));
        if (!enable) {
            // 禁用后立刻吊销会话并清在线标记（配合 UserSessionValidator 双重保证）
            logout(userId);
        }
    }

    @Override
    @Transactional
    public void updateUserRole(Long operatorId, Long userId, String userType) {
        if (!StringUtils.hasText(userType) || !ADMIN_CREATED_ROLES.contains(userType)) {
            throw new BusinessException(400, "userType 仅支持 student / coach / admin");
        }
        SysUser user = getById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        if (userId.equals(operatorId)) {
            throw new BusinessException(400, "不能修改自己的角色");
        }
        if (userType.equals(user.getUserType())) {
            return;
        }
        if ("admin".equals(user.getUserType())
                && user.getStatus() != null && user.getStatus() == 1
                && countActiveAdmins() <= 1) {
            throw new BusinessException(400, "不能修改最后一个管理员的角色");
        }
        update(new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getUserType, userType));
        // 角色变化后旧 token 的 userType 不再匹配；删除旧会话强制重新登录
        logout(userId);
    }

    @Override
    @Transactional
    public void resetPassword(Long userId, String newPassword) {
        if (!StringUtils.hasText(newPassword) || newPassword.length() < 6 || newPassword.length() > 32) {
            throw new BusinessException(400, "密码长度需为 6-32 个字符");
        }
        SysUser user = getById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        update(new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getPassword, hashPassword(newPassword)));
        // 重置密码后强制旧会话下线
        logout(userId);
    }

    @Override
    public void logout(Long userId) {
        if (userId == null) {
            return;
        }
        stringRedisTemplate.delete(USER_TOKEN_PREFIX + userId);
        stringRedisTemplate.delete(USER_ONLINE_PREFIX + userId);
        stringRedisTemplate.delete(WS_SESSIONS_PREFIX + userId);
    }

    @Override
    public SysUser getUserInfo(Long userId) {
        SysUser user = getById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        user.setPassword(null);
        user.setPermissions(PermissionCatalog.forRole(user.getUserType()));
        return user;
    }

    @Override
    @Transactional
    public void recharge(RechargeDTO rechargeDTO) {
        if (rechargeDTO == null || rechargeDTO.getUserId() == null || rechargeDTO.getHours() == null) {
            throw new BusinessException(400, "用户ID和充值课时不能为空");
        }
        if (rechargeDTO.getHours() <= 0 || rechargeDTO.getHours() > 999) {
            throw new BusinessException(400, "充值课时必须为 1-999 的正整数");
        }
        SysUser user = getById(rechargeDTO.getUserId());
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        if (!"student".equals(user.getUserType())) {
            throw new BusinessException(400, "只能为学生充值");
        }

        // 原子增加课时，避免并发“读-改-写”丢失更新
        int updated = baseMapper.addHours(rechargeDTO.getUserId(), rechargeDTO.getHours());
        if (updated == 0) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }

        RechargeRecord record = new RechargeRecord();
        record.setUserId(rechargeDTO.getUserId());
        record.setHours(rechargeDTO.getHours());
        record.setAmount(BigDecimal.ZERO);
        record.setRemark("管理员充值");
        rechargeRecordMapper.insert(record);
    }

    @Override
    public List<SysUser> getCoaches() {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUserType, "coach")
               .eq(SysUser::getStatus, 1);
        return list(wrapper);
    }

}
