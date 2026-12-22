/**
 * Compras y ventas (ADR-197): lo que compra y vende una persona o una tienda y lo que gana o pierde.
 * No sabe de permisos de tiendas: {@code shops} comprueba el papel y llama a
 * {@link com.hobbycenter.ledger.LedgerBooks} y {@link com.hobbycenter.ledger.TradeBooks} (intercambios, ADR-203). Depende de Content y Configuration (el item y su hobby),
 * Collection (lo que costó y lo que vale, y los traspasos), Files (portadas) e Identity (datos personales).
 */
@ApplicationModule(displayName = "Ledger")
package com.hobbycenter.ledger;

import org.springframework.modulith.ApplicationModule;
