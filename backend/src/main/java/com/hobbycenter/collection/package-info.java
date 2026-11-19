/**
 * Collection: relación del usuario con los items (colección, wishlist, seguimiento),
 * hobbies que sigue y listas personalizadas (ver Documentacion/03-dominios-ddd.md#collection).
 * Depende de Content, Configuration, Identity y Entitlements. API pública: eventos de
 * {@link com.hobbycenter.collection.CollectionEvents}.
 */
@ApplicationModule(displayName = "Collection")
package com.hobbycenter.collection;

import org.springframework.modulith.ApplicationModule;
