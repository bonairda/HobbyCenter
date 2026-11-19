/**
 * Files: subida de ficheros a almacenamiento S3, metadatos y URLs firmadas (ver
 * Documentacion/03-dominios-ddd.md#transversales). No depende de ningún módulo de
 * negocio. API pública: {@link com.hobbycenter.files.FileCatalog} e
 * {@link com.hobbycenter.files.ImageStore}.
 */
@ApplicationModule(displayName = "Files")
package com.hobbycenter.files;

import org.springframework.modulith.ApplicationModule;
