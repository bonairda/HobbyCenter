/**
 * Collection: relación del usuario con los items (colección, wishlist, seguimiento),
 * hobbies que sigue y listas personalizadas (ver Documentacion/03-dominios-ddd.md#collection).
 * Depende de Content, Configuration, Identity, Entitlements e Integration ({@code MemberLists} y {@code LivePrices}). API pública: eventos de
 * {@link com.hobbycenter.collection.CollectionEvents}, {@link com.hobbycenter.collection.ListCatalog}
 * {@link com.hobbycenter.collection.CollectionInsights} (datos de widgets) y
 * {@link com.hobbycenter.collection.CollectionTransfers} (traspasos del mercado),
 * {@link com.hobbycenter.collection.ItemPrices} y {@link com.hobbycenter.collection.PriceWatch} (precios) y
 * {@link com.hobbycenter.collection.RecordPreferences} (lo que sale ya puesto al apuntar algo).
 */
@ApplicationModule(displayName = "Collection")
package com.hobbycenter.collection;

import org.springframework.modulith.ApplicationModule;
