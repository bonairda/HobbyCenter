package com.hobbycenter.files;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * La implementa cada módulo que guarda ids de ficheros (avatares, portadas, fotos…). Files
 * la usa para borrar los ficheros que nadie usa (subidas abandonadas, portadas sustituidas,
 * importaciones fallidas): un fichero es huérfano si ningún módulo lo reclama.
 */
public interface FileReferences {

	/** De estos ficheros, los que usa este módulo (aunque sea en contenido borrado). */
	Set<UUID> inUse(Collection<UUID> fileIds);

}
