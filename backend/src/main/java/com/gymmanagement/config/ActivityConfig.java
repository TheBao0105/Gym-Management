package com.gymmanagement.config;

import com.gymmanagement.enums.account.Role;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.service.training.ActivityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Set;

@Configuration
@RequiredArgsConstructor
public class ActivityConfig implements WebMvcConfigurer, HandlerInterceptor {
    private final ActivityService activity;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).excludePathPatterns("/activity/**", "/ai/**");
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (ex != null || response.getStatus()/100 != 2 ||
                !Set.of("POST","PUT","PATCH","DELETE").contains(request.getMethod())) return;
        String route = String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        if (route.startsWith("/auth/") && !route.contains("reset-code")) return;
        // Business changes have committed even if the separate audit write fails.
        activity.changed();
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails actor
                && (actor.getRole() == Role.ADMIN || actor.getRole() == Role.EMPLOYEE)) {
            // Never store the request body, query, or transfer codes in the operational log.
            var path = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            if (path instanceof java.util.Map<?,?> ids && ids.get("id") instanceof String id && id.matches("[0-9]+")) {
                route = route.replace("{id}", id);
            }
            activity.audit(actor.getId(), request.getMethod() + " " + route);
        }
    }
}
