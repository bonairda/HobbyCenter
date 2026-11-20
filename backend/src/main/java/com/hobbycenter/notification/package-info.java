/**
 * Notification: bandeja de notificaciones in-app y preferencias por tipo (Fase 8). Escucha
 * eventos de Identity (seguidores, amistades), Social (comentarios, reacciones,
 * menciones), Content (revisión de propuestas) y Community (respuestas, menciones,
 * solicitudes de entrada). Email y web push llegan en la Fase 9;
 * el envío de emails transaccionales es infraestructura en {@code shared.mail}
 * (ADR-044). No expone API a otros módulos.
 */
@ApplicationModule(displayName = "Notification")
package com.hobbycenter.notification;

import org.springframework.modulith.ApplicationModule;
