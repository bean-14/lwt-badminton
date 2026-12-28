package edu.scau.mis.lwt.service.impl;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.ObjectMetadata;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.exception.ErrorCode;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.service.AvatarService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

/**
 * 头像上传/删除实现。
 * <p>
 * 存储策略（app.avatar.storage）：
 * <ul>
 *   <li>auto（默认）：OSS 四项配置齐全则用阿里云 OSS，否则落本地磁盘（开发/无凭证时）；</li>
 *   <li>oss：强制 OSS（配置不全启动失败，避免“以为上了 OSS 其实落本地”）；</li>
 *   <li>local：强制本地 uploads（由 /uploads/** 静态访问）。</li>
 * </ul>
 * OSS 配置只从环境变量读取：OSS_ENDPOINT / OSS_BUCKET / OSS_ACCESS_KEY_ID /
 * OSS_ACCESS_KEY_SECRET，可选 OSS_PUBLIC_BASE_URL。
 */
@Service
public class AvatarServiceImpl implements AvatarService {

    private static final Logger log = LoggerFactory.getLogger(AvatarServiceImpl.class);

    private static final String KEY_PREFIX = "avatars/";
    private static final String LOCAL_URL_PREFIX = "/uploads/";

    @Autowired
    private SysUserMapper sysUserMapper;

    @Value("${app.avatar.storage:auto}")
    private String storageMode;

    @Value("${app.avatar.max-size-kb:2048}")
    private long maxSizeKb;

    @Value("${app.avatar.local-dir:uploads}")
    private String localDir;

    @Value("${app.avatar.public-base-url:/uploads}")
    private String localPublicBaseUrl;

    @Value("${app.oss.endpoint:}")
    private String ossEndpoint;

    @Value("${app.oss.bucket:}")
    private String ossBucket;

    @Value("${app.oss.access-key-id:}")
    private String ossAccessKeyId;

    @Value("${app.oss.access-key-secret:}")
    private String ossAccessKeySecret;

    @Value("${app.oss.public-base-url:}")
    private String ossPublicBaseUrl;

    private boolean useOss;
    private Path localRoot;
    private OSS ossClient;
    private String publicBaseUrl;

    @PostConstruct
    public void init() {
        String mode = StringUtils.hasText(storageMode) ? storageMode.trim().toLowerCase(Locale.ROOT) : "auto";
        boolean ossConfigured = StringUtils.hasText(ossEndpoint)
                && StringUtils.hasText(ossBucket)
                && StringUtils.hasText(ossAccessKeyId)
                && StringUtils.hasText(ossAccessKeySecret);
        if ("oss".equals(mode)) {
            if (!ossConfigured) {
                throw new IllegalStateException(
                        "app.avatar.storage=oss 但 OSS 配置不完整：请设置 OSS_ENDPOINT/OSS_BUCKET/OSS_ACCESS_KEY_ID/OSS_ACCESS_KEY_SECRET");
            }
            useOss = true;
        } else if ("local".equals(mode)) {
            useOss = false;
        } else {
            useOss = ossConfigured;
        }

        if (useOss) {
            ossClient = new OSSClientBuilder().build(ossEndpoint, ossAccessKeyId, ossAccessKeySecret);
            publicBaseUrl = trimTrailingSlash(StringUtils.hasText(ossPublicBaseUrl)
                    ? ossPublicBaseUrl : defaultOssPublicBase());
            log.info("Avatar storage: Aliyun OSS bucket={}, publicBase={}", ossBucket, publicBaseUrl);
        } else {
            try {
                localRoot = Paths.get(localDir).toAbsolutePath().normalize();
                Files.createDirectories(localRoot);
            } catch (IOException e) {
                throw new IllegalStateException("无法创建头像本地目录: " + localDir, e);
            }
            publicBaseUrl = trimTrailingSlash(StringUtils.hasText(localPublicBaseUrl) ? localPublicBaseUrl : "/uploads");
            log.info("Avatar storage: local dir={}, publicBase={} (未配置 OSS 时自动使用本地；生产可设 AVATAR_STORAGE=oss)",
                    localRoot, publicBaseUrl);
        }
    }

    @PreDestroy
    public void destroy() {
        if (ossClient != null) {
            try {
                ossClient.shutdown();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public String upload(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择头像图片");
        }
        long maxBytes = maxSizeKb * 1024L;
        if (file.getSize() > maxBytes) {
            throw new BusinessException(400, "头像大小不能超过 " + formatMaxSize());
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(400, "头像读取失败，请重试");
        }
        if (bytes.length > maxBytes) {
            throw new BusinessException(400, "头像大小不能超过 " + formatMaxSize());
        }
        String ext = detectExtension(bytes);
        if (ext == null) {
            throw new BusinessException(400, "仅支持 JPG、PNG、WebP 格式的图片");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        String oldUrl = user.getAvatarUrl();
        String key = KEY_PREFIX + userId + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        String url = store(key, bytes, ext);
        int updated = sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getAvatarUrl, url));
        if (updated == 0) {
            try {
                deleteStored(url);
            } catch (Exception ignored) {
            }
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        if (StringUtils.hasText(oldUrl) && !oldUrl.equals(url)) {
            try {
                deleteStored(oldUrl);
            } catch (Exception e) {
                log.warn("Failed to delete old avatar {}: {}", oldUrl, e.getMessage());
            }
        }
        return url;
    }

    @Override
    public void delete(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_EXIST);
        }
        String oldUrl = user.getAvatarUrl();
        sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getAvatarUrl, null));
        if (StringUtils.hasText(oldUrl)) {
            try {
                deleteStored(oldUrl);
            } catch (Exception e) {
                log.warn("Failed to delete avatar {}: {}", oldUrl, e.getMessage());
            }
        }
    }

    private String store(String key, byte[] bytes, String ext) {
        try {
            if (useOss) {
                ObjectMetadata metadata = new ObjectMetadata();
                metadata.setContentLength(bytes.length);
                metadata.setContentType(ext.equals("jpg") ? "image/jpeg" : "image/" + ext);
                metadata.setCacheControl("public, max-age=31536000, immutable");
                ossClient.putObject(ossBucket, key, new ByteArrayInputStream(bytes), metadata);
            } else {
                Path target = localRoot.resolve(key).normalize();
                if (!target.startsWith(localRoot)) {
                    throw new IllegalArgumentException("invalid avatar key");
                }
                Files.createDirectories(target.getParent());
                Files.write(target, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
            return publicBaseUrl + "/" + key;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("Avatar upload failed: {}", e.getMessage(), e);
            throw new BusinessException(500, "头像上传失败，请稍后重试");
        }
    }

    /**
     * 删除本服务存储的头像对象（只处理属于当前 publicBaseUrl / 本地前缀的 URL，外链忽略）
     */
    private void deleteStored(String url) throws IOException {
        if (!StringUtils.hasText(url)) {
            return;
        }
        String prefix = publicBaseUrl + "/";
        String key = null;
        if (url.startsWith(prefix)) {
            key = url.substring(prefix.length());
        } else if (url.startsWith(LOCAL_URL_PREFIX)) {
            key = url.substring(LOCAL_URL_PREFIX.length());
        }
        if (!StringUtils.hasText(key) || key.contains("..")) {
            return;
        }
        if (useOss) {
            ossClient.deleteObject(ossBucket, key);
        } else {
            Path target = localRoot.resolve(key).normalize();
            if (target.startsWith(localRoot)) {
                Files.deleteIfExists(target);
            }
        }
    }

    /** 用文件头魔数判断真实图片类型，不信任原始文件名/Content-Type */
    private String detectExtension(byte[] b) {
        if (b == null || b.length < 12) {
            return null;
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "png";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private String formatMaxSize() {
        if (maxSizeKb >= 1024) {
            long mb = maxSizeKb / 1024;
            return mb + "MB";
        }
        return maxSizeKb + "KB";
    }

    private String defaultOssPublicBase() {
        String host = ossEndpoint == null ? "" : ossEndpoint.trim();
        if (host.startsWith("http://") || host.startsWith("https://")) {
            try {
                host = URI.create(host).getHost();
            } catch (Exception ignored) {
            }
        }
        host = host.replaceAll("/+$", "");
        return "https://" + ossBucket + "." + host;
    }

    private String trimTrailingSlash(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().replaceAll("/+$", "");
    }
}
