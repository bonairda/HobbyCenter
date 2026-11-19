package com.hobbycenter.shared.config;

import java.time.Clock;
import java.util.UUID;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Configuración transversal: auditoría JPA (created_by/updated_by), tareas
 * asíncronas (listeners de eventos entre módulos), tareas programadas, caché en
 * memoria (definiciones de configuración) y OpenAPI.
 */
@Configuration
@EnableJpaAuditing(auditorAwareRef = "currentUserAuditor")
@EnableAsync
@EnableCaching
@EnableScheduling
public class PlatformConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	AuditorAware<UUID> currentUserAuditor() {
		return CurrentUser::idIfPresent;
	}

	@Bean
	OpenAPI hobbyCenterOpenApi() {
		return new OpenAPI().info(new Info().title("HobbyCenter API").version("v1"))
			.components(new Components().addSecuritySchemes("bearer",
					new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
			.addSecurityItem(new SecurityRequirement().addList("bearer"));
	}

}
