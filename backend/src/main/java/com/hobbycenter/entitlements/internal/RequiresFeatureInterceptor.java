package com.hobbycenter.entitlements.internal;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.entitlements.RequiresFeature;
import com.hobbycenter.shared.security.CurrentUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Aplica {@link RequiresFeature} en los controllers. */
@Configuration
class RequiresFeatureInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private final EntitlementService entitlements;

	RequiresFeatureInterceptor(EntitlementService entitlements) {
		this.entitlements = entitlements;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**");
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (handler instanceof HandlerMethod method) {
			RequiresFeature annotation = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(),
					RequiresFeature.class);
			if (annotation == null) {
				annotation = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RequiresFeature.class);
			}
			if (annotation != null) {
				entitlements.require(CurrentUser.id(), annotation.value());
			}
		}
		return true;
	}

}
