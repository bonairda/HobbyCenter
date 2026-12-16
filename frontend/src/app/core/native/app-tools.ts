import { registerPlugin } from '@capacitor/core';

export type AppPermission = 'camera' | 'location' | 'notifications';
/** {@code prompt}: se puede pedir; {@code denied}: solo se cambia en los ajustes de Android. */
export type AppPermissionState = 'granted' | 'prompt' | 'denied';

/**
 * Complemento propio de la app (AppToolsPlugin.java, ADR-126). Un APK anterior no lo lleva: cada
 * llamada falla y quien la hace tiene que contar con ello. Importar siempre de forma diferida.
 */
export const AppTools = registerPlugin<{
  permissions(): Promise<Record<AppPermission, AppPermissionState>>;
  requestPermissions(options: { permissions: AppPermission[] }): Promise<unknown>;
  openSettings(options: { notifications: boolean }): Promise<void>;
  share(options: { title: string; url: string }): Promise<void>;
  saveFile(options: { name: string; type: string; data: string }): Promise<{ saved: boolean }>;
}>('AppTools');
