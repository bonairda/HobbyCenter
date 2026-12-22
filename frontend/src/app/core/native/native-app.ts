import { effect, inject, Injectable, NgZone, untracked } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import { registerPlugin, SystemBars, SystemBarsStyle } from '@capacitor/core';
import { PushNotifications } from '@capacitor/push-notifications';
import { Api } from '../../api/api';
import { registerMyMobileDevice } from '../../api/fn/notification-controller/register-my-mobile-device';
import { removeMyMobileDevice } from '../../api/fn/notification-controller/remove-my-mobile-device';
import { AuthService } from '../auth/auth.service';
import { ThemeMode, ThemeService } from '../theme/theme.service';

import { isNativeApp } from './platform';

/**
 * Complemento propio de la app (PushSupportPlugin.java): dice si el APK lleva Firebase. Sin él,
 * {@code PushNotifications.register()} no falla con un error: cierra la app.
 */
const PushSupport = registerPlugin<{ available(): Promise<{ value: boolean }> }>('PushSupport');

/**
 * Avisos en este móvil: {@code on}; {@code denied}, sin permiso de Android; {@code apk}, la app
 * instalada no lleva Firebase; {@code error}, Google no ha dado el identificador del móvil;
 * {@code server}, el servidor no tiene Firebase (lo sabe la pantalla de ajustes).
 */
export type AppPushState = 'on' | 'denied' | 'apk' | 'error' | 'server';

const BAR_STYLES: Record<ThemeMode, SystemBarsStyle> = {
  SYSTEM: SystemBarsStyle.Default,
  LIGHT: SystemBarsStyle.Light,
  DARK: SystemBarsStyle.Dark,
};

/**
 * Integración con la app Android (ADR-058). La app carga la web desplegada en un WebView;
 * este servicio añade lo nativo: enlaces que abren la app (App Links) y vuelven a la ruta,
 * botón atrás, avisos push por FCM (registro del token con sesión iniciada, baja al cerrar
 * sesión y navegación al pulsar un aviso) y cierre del navegador del sistema tras el login
 * con Google. En el navegador no hace nada.
 */
@Injectable({ providedIn: 'root' })
export class NativeApp {
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly auth = inject(AuthService);
  private readonly api = inject(Api);
  private readonly zone = inject(NgZone);
  private readonly theme = inject(ThemeService);
  private pushToken: string | null = null;
  private started = false;

  constructor() {
    if (!isNativeApp()) return;
    // Con sesión: registrar el móvil para los avisos push
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        if (logged) void this.registerPush();
      });
    });
    // Los iconos de las barras del sistema, legibles sobre el tema elegido en HobbyCenter
    effect(() => {
      void SystemBars.setStyle({ style: BAR_STYLES[this.theme.mode()] }).catch(() => undefined);
    });
    this.auth.onLogout(() => this.unregisterPush());
  }

  /** Se llama una vez al arrancar la app. */
  start(): void {
    if (!isNativeApp() || this.started) return;
    this.started = true;
    NativeApp.markTextZoom(document);
    // Enlace de HobbyCenter abierto desde fuera (o vuelta del login con Google): ir a esa ruta
    void App.addListener('appUrlOpen', ({ url }) => {
      const path = NativeApp.pathOf(url);
      if (path) {
        void Browser.close().catch(() => undefined);
        this.zone.run(() => void this.router.navigateByUrl(path));
      }
    });
    void App.addListener('backButton', ({ canGoBack }) => {
      // Con algo abierto encima (una imagen, un diálogo), atrás lo cierra y no cambia de pantalla
      const open = this.dialog.openDialogs.at(-1);
      if (open) {
        this.zone.run(() => !open.disableClose && open.close());
      } else if (canGoBack && this.router.url !== '/') {
        window.history.back();
      } else {
        void App.exitApp();
      }
    });
    // Canal de los avisos (Android 8+); FCM lo usa por defecto (default_notification_channel_id)
    void PushNotifications.createChannel({
      id: 'default',
      name: 'HobbyCenter',
      importance: 4,
      visibility: 1,
    }).catch(() => undefined);
    void PushNotifications.addListener('registration', ({ value }) => {
      this.pushToken = value;
      if (this.auth.isAuthenticated()) {
        void this.api
          .invoke(registerMyMobileDevice, { body: { platform: 'ANDROID', token: value } })
          .catch(() => undefined);
      }
    });
    // Aviso pulsado: abrir su enlace
    void PushNotifications.addListener('pushNotificationActionPerformed', ({ notification }) => {
      const path = notification.data?.path;
      if (typeof path === 'string' && path.startsWith('/') && !path.startsWith('//')) {
        this.zone.run(() => void this.router.navigateByUrl(path));
      }
    });
  }

  /**
   * Ruta de la web contenida en un enlace de la app ({@code https://dominio/ruta?x#y}). Android abre
   * también con la app la vuelta de Google o de Steam al servidor, que no es una pantalla: cómo acabó
   * se pregunta en /auth/app-callback (ADR-229).
   */
  static pathOf(url: string): string | null {
    try {
      const u = new URL(url);
      if (u.pathname.startsWith('/api/')) {
        const state = u.searchParams.get('state');
        return (
          '/auth/app-callback?' +
          (state ? 'state=' + encodeURIComponent(state) : 'error=oauth-failed')
        );
      }
      const path = u.pathname + u.search + u.hash;
      return path.startsWith('/') && !path.startsWith('//') ? path : null;
    } catch {
      return null;
    }
  }

  /** Android agranda la letra de la app con la del sistema; los iconos lo necesitan saber. */
  static markTextZoom(doc: Document): void {
    const probe = doc.createElement('div');
    probe.style.cssText = 'position:absolute;visibility:hidden;font-size:100px;line-height:1';
    probe.textContent = 'x';
    doc.body.append(probe);
    doc.documentElement.classList.toggle('text-zoomed', probe.offsetHeight > 102);
    probe.remove();
  }

  /** Cómo están los avisos en este móvil; si hace falta, vuelve a pedirlos y espera el registro. */
  async pushState(): Promise<AppPushState> {
    const ready = await PushSupport.available().catch(() => ({ value: false }));
    if (!ready.value) return 'apk';
    await this.registerPush();
    const status = await PushNotifications.checkPermissions().catch(() => null);
    if (status?.receive !== 'granted') return 'denied';
    for (let i = 0; i < 20 && !this.pushToken; i++) await new Promise((r) => setTimeout(r, 250));
    return this.pushToken ? 'on' : 'error';
  }

  private async registerPush(): Promise<void> {
    try {
      // Un APK anterior a este complemento responde con un error: tampoco se registra
      if (!(await PushSupport.available()).value) return;
      let status = await PushNotifications.checkPermissions();
      if (status.receive === 'prompt' || status.receive === 'prompt-with-rationale') {
        status = await PushNotifications.requestPermissions();
      }
      if (status.receive !== 'granted') return;
      if (this.pushToken) {
        await this.api.invoke(registerMyMobileDevice, {
          body: { platform: 'ANDROID', token: this.pushToken },
        });
      } else {
        await PushNotifications.register();
      }
    } catch {
      // Sin Firebase configurado en la app o sin permiso: la app funciona sin push
    }
  }

  private async unregisterPush(): Promise<void> {
    if (!this.pushToken) return;
    await this.api
      .invoke(removeMyMobileDevice, { body: { platform: 'ANDROID', token: this.pushToken } })
      .catch(() => undefined);
  }
}
