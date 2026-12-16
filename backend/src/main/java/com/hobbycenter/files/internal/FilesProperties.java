package com.hobbycenter.files.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Configuración de Files ({@code hobbycenter.files.*}).
 *
 * @param endpoint endpoint S3 (vacío = AWS); en local SeaweedFS en
 * {@code http://localhost:8333}
 * @param publicEndpoint dirección con la que el navegador descarga los ficheros (URLs
 * firmadas); vacío = la de {@code endpoint}. Hace falta si el almacén solo se ve desde
 * dentro del servidor (ADR-118)
 * @param bucket bucket único; la clave del objeto lleva el propósito como prefijo
 * @param createBucket crear el bucket si no existe (solo desarrollo)
 * @param maxImageSize tamaño máximo de una imagen
 * @param urlValidity validez de las URLs firmadas
 * @param maxUploadsPerHour subidas por usuario y hora (además de la cuota
 * {@code files.max_storage_mb} de su plan)
 * @param orphanAge edad a partir de la cual un fichero que nadie usa se borra
 */
@ConfigurationProperties("hobbycenter.files")
record FilesProperties(String endpoint, String publicEndpoint, @DefaultValue("us-east-1") String region,
		@DefaultValue("hobbycenter") String bucket, String accessKey, String secretKey,
		@DefaultValue("false") boolean createBucket, @DefaultValue("5MB") DataSize maxImageSize,
		@DefaultValue("1h") Duration urlValidity, @DefaultValue("60") int maxUploadsPerHour,
		@DefaultValue("24h") Duration orphanAge) {
}
