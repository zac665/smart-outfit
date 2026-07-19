package com.smartfitout.config;

import com.smartfitout.Interceptor.JwtInterceptor;
import com.smartfitout.Interceptor.RefreshInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@Slf4j
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${upload.avatar-dir}")
    private String avatarDir;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-New-Token")
                .allowCredentials(true)
                .maxAge(3600);
    }

    private final JwtInterceptor jwtInterceptor;
    private final RefreshInterceptor refreshInterceptor;
    public WebMvcConfig(JwtInterceptor jwtInterceptor, RefreshInterceptor refreshInterceptor) {
        this.jwtInterceptor = jwtInterceptor;
        this.refreshInterceptor = refreshInterceptor;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 将 /uploads/** 映射到本地文件系统
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:" + avatarDir.replace("avatar/", ""));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // JwtInterceptor 必须先执行：校验token + 设置UserContext
        log.info("JwtInterceptor注册");
        registry.addInterceptor(jwtInterceptor)
                .excludePathPatterns("/user/login",
                        "/user/register",
                        "/user/refresh",
                        "/uploads/**",
                        "/ai/chat/stream")
                .addPathPatterns("/**");

        // RefreshInterceptor 后执行：依赖 UserContext 中的 userId
        log.info("RefreshInterceptor注册");
        registry.addInterceptor(refreshInterceptor)
                .excludePathPatterns("/user/login",
                        "/user/register",
                        "/user/refresh",
                        "/ai/chat/stream",
                        "/uploads/**")
                .addPathPatterns("/**");
    }
}
