package com.hobbycenter.identity.config;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Seguridad de la API: stateless, JWT HS256 de acceso y autorización por
 * autoridades (roles {@code ROLE_*} + permisos) incluidas en el token.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

	public static final String AUTHORITIES_CLAIM = "authorities";

	/** Lo que se podría leer sin cuenta si {@code hobbycenter.security.login-required} fuera falso (ADR-130). */
	private static final String[] VISITOR_READS = {
			"/api/v1/users/*", "/api/v1/hobbies", "/api/v1/hobbies/**", "/api/v1/navigation/public", "/api/v1/items",
			"/api/v1/items/**", "/api/v1/users/*/collection", "/api/v1/users/*/wishlist", "/api/v1/users/*/lists",
			"/api/v1/lists/*", "/api/v1/users/*/dashboards", "/api/v1/notifications/push-config", "/api/v1/communities",
			"/api/v1/communities/*", "/api/v1/communities/*/members", "/api/v1/communities/*/search",
			"/api/v1/forums/*/topics", "/api/v1/topics/*", "/api/v1/users/*/followers", "/api/v1/users/*/following",
			"/api/v1/users/*/activity", "/api/v1/activities/*", "/api/v1/activities/*/comments", "/api/v1/dashboards/*",
			"/api/v1/dashboards/*/widgets/*/data", "/api/v1/news", "/api/v1/users/*/stats", "/api/v1/users/*/goals",
			"/api/v1/users/*/year/*", "/api/v1/users/*/achievements", "/api/v1/users/*/reviews", "/api/v1/reviews/*/replies",
			"/api/v1/plans", "/api/v1/marketplace/listings", "/api/v1/marketplace/listings/*",
			"/api/v1/marketplace/protected-payments", "/api/v1/users/*/feedback", "/api/v1/releases", "/api/v1/releases/*",
			"/api/v1/ai/status", "/api/v1/shops/*", "/api/v1/shops/*/catalog", "/api/v1/shops/*/sales", "/api/v1/shop-offers",
			"/api/v1/shops", "/api/v1/shops/*/events", "/api/v1/shops/*/reviews", "/api/v1/shops/*/follow",
			"/api/v1/shop-events", "/api/v1/shop-events/*", "/api/v1/search", "/api/v1/announcements/active" };

	@ConfigurationProperties("hobbycenter.cors")
	public record CorsProperties(List<String> allowedOrigins) {
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthRateLimitFilter rateLimitFilter,
			com.hobbycenter.shared.security.MfaGuard mfaGuard,
			@Value("${hobbycenter.security.login-required:true}") boolean loginRequired,
			@Value("${hobbycenter.security.requests-per-minute:1200}") int requestsPerMinute)
			throws Exception {
		http.csrf(csrf -> csrf.disable()) // API stateless con Bearer; la cookie de refresh es SameSite=Strict
			.cors(Customizer.withDefaults())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.httpBasic(b -> b.disable())
			.formLogin(f -> f.disable())
			.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.oauth2ResourceServer(rs -> rs.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
				.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.addFilterBefore(rateLimitFilter,
					org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
			// Tope general por persona (ADR-207)
			.addFilterAfter(new RequestLimitFilter(requestsPerMinute),
					org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class)
			// «Ver como esta persona»: solo lectura (ADR-089)
			.addFilterAfter(new ImpersonationReadOnlyFilter(), RequestLimitFilter.class)
			// El panel exige la verificación en dos pasos (ADR-093)
			.addFilterAfter(new AdminMfaFilter(mfaGuard), ImpersonationReadOnlyFilter.class)
			// «Ver como usuario»: sin los permisos del equipo (ADR-292)
			.addFilterAfter(new ViewAsUserFilter(), AdminMfaFilter.class)
			.authorizeHttpRequests(auth -> auth
				// Despachos internos de respuestas asíncronas (SSE) y de errores: la petición original ya se autorizó
				.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR)
				.permitAll()
				.requestMatchers("/actuator/health/**", "/actuator/info", "/v3/api-docs/**", "/swagger-ui/**",
						"/swagger-ui.html", "/error", "/.well-known/assetlinks.json")
				.permitAll()
				.requestMatchers("/api/v1/system/**", "/api/v1/auth/**", "/api/v1/notifications/unsubscribe",
						"/api/v1/webhooks/billing")
				.permitAll()
				// Imágenes públicas: el navegador las pide sin el token (<img>); su dirección no se puede adivinar
				.requestMatchers(HttpMethod.GET, "/api/v1/files/*")
				.permitAll()
				// El enlace del calendario, que lee el móvil sin sesión: su dirección es la llave (ADR-340)
				.requestMatchers(HttpMethod.GET, "/api/v1/calendar/*")
				.permitAll())
			.authorizeHttpRequests(auth -> {
				// El resto, solo con cuenta (ADR-130)
				if (!loginRequired) {
					auth.requestMatchers(HttpMethod.GET, VISITOR_READS).permitAll();
				}
				auth.requestMatchers("/api/v1/admin/**").hasAuthority("admin.access").anyRequest().authenticated();
			});
		return http.build();
	}

	/** El filtro solo debe ejecutarse dentro de la cadena de seguridad, no como filtro de servlet. */
	@Bean
	FilterRegistrationBean<AuthRateLimitFilter> authRateLimitFilterRegistration(AuthRateLimitFilter filter) {
		FilterRegistrationBean<AuthRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
		registration.setEnabled(false);
		return registration;
	}

	JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
		authorities.setAuthoritiesClaimName(AUTHORITIES_CLAIM);
		authorities.setAuthorityPrefix("");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(authorities);
		return converter;
	}

	@Bean
	SecretKey jwtSigningKey(IdentityProperties props) {
		return new SecretKeySpec(props.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey jwtSigningKey) {
		return NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(CorsProperties props) {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(props.allowedOrigins());
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("*"));
		config.setExposedHeaders(List.of("ETag", "Location"));
		config.setAllowCredentials(true);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);
		return source;
	}

}
