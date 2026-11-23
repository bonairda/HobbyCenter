package com.hobbycenter.files;

import java.net.URI;
import java.time.Duration;

/**
 * Almacenamiento de objetos (S3 en local y producción). Es una interfaz para poder
 * sustituirlo en los tests.
 */
public interface ObjectStorage {

	void put(String bucket, String key, byte[] content, String contentType);

	URI presignedGet(String bucket, String key, Duration validity);

	void delete(String bucket, String key);

	/** Contenido de un objeto (p.ej. para generar miniaturas de ficheros antiguos). */
	byte[] get(String bucket, String key);

}
