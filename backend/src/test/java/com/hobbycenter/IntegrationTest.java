package com.hobbycenter;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Test de integración con la aplicación completa, PostgreSQL real
 * (Testcontainers) y emails capturados en memoria.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = { "hobbycenter.identity.auth-rate-limit-per-minute=10000",
		"hobbycenter.identity.bootstrap-admin-emails=admin@test.hobbycenter", "hobbycenter.security.mfa-required=false",
		// Las reglas de visibilidad se prueban también sin sesión; la exigencia, en LoginRequiredTests (ADR-130)
		"hobbycenter.security.login-required=false",
		// Lo recordado un minuto (ADR-208) no dejaría ver al momento lo que crea cada prueba
		"hobbycenter.catalog.memory=0s" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, TestMailConfiguration.class, TestStorageConfiguration.class })
public @interface IntegrationTest {

}
