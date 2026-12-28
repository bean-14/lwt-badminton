package edu.scau.mis.lwt.common.config;

import edu.scau.mis.lwt.common.interceptor.JwtInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Autowired
    private JwtInterceptor jwtInterceptor;

    /**
     * 允许跨域的前端 Origin 白名单（逗号分隔，可用 CORS_ALLOWED_ORIGINS 覆盖）。
     * 默认值覆盖本地 Vite 端口与微信小程序 WebSocket 来源；生产部署请改为实际域名。
     */
    @Value("${app.cors.allowed-origins:http://localhost:8848,http://127.0.0.1:8848,http://localhost:8849,http://127.0.0.1:8849,http://localhost:5173,http://127.0.0.1:5173,https://servicewechat.com}")
    private String[] allowedOrigins;

    /** 头像本地存储目录（OSS 模式时该静态映射不会被使用；本地/auto 兜底时由 /uploads/** 暴露） */
    @Value("${app.avatar.local-dir:uploads}")
    private String avatarLocalDir;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/auth/login", "/auth/register", "/uploads/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                // 导出 Excel 时前端/调用方可读取文件名（Content-Disposition）
                .exposedHeaders("Content-Disposition")
                .allowCredentials(true);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 头像本地存储访问：GET /uploads/avatars/...（公开，不要求登录；OSS 模式下使用 OSS 公网 URL）
        String location = Paths.get(avatarLocalDir).toAbsolutePath().normalize().toUri().toString();
        if (!location.endsWith("/")) {
            location += "/";
        }
        registry.addResourceHandler("/uploads/**").addResourceLocations(location);
    }
}
