package com.hobbycenter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.modulith.Modulithic;

/**
 * HobbyCenter: monolito modular (Spring Modulith). Cada subpaquete directo de
 * {@code com.hobbycenter} es un módulo (bounded context). Ver
 * Documentacion/02-arquitectura.md.
 */
@Modulithic(sharedModules = "shared")
@SpringBootApplication
@ConfigurationPropertiesScan
public class HobbycenterApplication {

	public static void main(String[] args) {
		SpringApplication.run(HobbycenterApplication.class, args);
	}

}
