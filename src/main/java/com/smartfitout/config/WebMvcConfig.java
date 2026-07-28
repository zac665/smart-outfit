package com.smartfitout.config;

import com.smartfitout.Interceptor.JwtInterceptor;
import com.smartfitout.Interceptor.RateLimitInterceptor;
import com.smartfitout.Interceptor.RefreshInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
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
    public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
        // SSE 流式响应设置 5 分钟超时，防止恶意客户端无限挂起连接
        configurer.setDefaultTimeout(5 * 60 * 1000L);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                .allowedMethods("GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-New-Token")
                .allowCredentials(true)
                .maxAge(3600);
    }

    private final JwtInterceptor jwtInterceptor;
    private final RefreshInterceptor refreshInterceptor;
    private final RateLimitInterceptor rateLimitInterceptor;

    public WebMvcConfig(JwtInterceptor jwtInterceptor,
                        RefreshInterceptor refreshInterceptor,
                        RateLimitInterceptor rateLimitInterceptor) {
        this.jwtInterceptor = jwtInterceptor;
        this.refreshInterceptor = refreshInterceptor;
        this.rateLimitInterceptor = rateLimitInterceptor;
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
                        "/uploads/**")
                .addPathPatterns("/**");

        // RefreshInterceptor 后执行：依赖 UserContext 中的 userId
        log.info("RefreshInterceptor注册");
        registry.addInterceptor(refreshInterceptor)
                .excludePathPatterns("/user/login",
                        "/user/register",
                        "/user/refresh",
                        "/uploads/**")
                .addPathPatterns("/**");

        log.info("RateLimitInterceptor注册");
        registry.addInterceptor(rateLimitInterceptor)
                .addPathPatterns("/ai/chat", "/ai/chat/stream",
                        "/ai/chat/memory", "/ai/chat/memory/stream");
    }
}
