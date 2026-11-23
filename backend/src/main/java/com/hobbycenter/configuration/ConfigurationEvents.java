package com.hobbycenter.configuration;

import java.util.UUID;

/** Eventos de Configuration. */
public final class ConfigurationEvents {

	private ConfigurationEvents() {
	}

	/**
	 * Se publicó una versión del schema de un tipo de contenido (Content reindexa la búsqueda
	 * de sus items: pueden haber cambiado los atributos {@code searchable}).
	 */
	public record SchemaPublished(UUID contentTypeId, UUID schemaId, int version) {
	}

}
