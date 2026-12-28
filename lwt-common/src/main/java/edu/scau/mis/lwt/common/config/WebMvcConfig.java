package edu.scau.mis.lwt.common.config;

import edu.scau.mis.lwt.common.interceptor.JwtInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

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

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/auth/login", "/auth/register");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
    }
}
