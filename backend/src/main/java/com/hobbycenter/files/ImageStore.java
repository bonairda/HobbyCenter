package com.hobbycenter.files;

import java.util.UUID;

import com.hobbycenter.files.FileCatalog.FilePurpose;

/**
 * Guarda imágenes obtenidas por otros módulos (p.ej. portadas importadas de IGDB) con
 * las mismas validaciones que una subida: tipo detectado por contenido y tamaño máximo.
 */
public interface ImageStore {

	/** Propietario de los ficheros creados por procesos del sistema (jobs programados). */
	UUID SYSTEM_OWNER = new UUID(0L, 0L);

	/**
	 * @throws com.hobbycenter.shared.web.ApiException si no es una imagen válida
	 */
	UUID storeImage(UUID ownerId, FilePurpose purpose, String name, byte[] content);

}
