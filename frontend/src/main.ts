import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { showIconsWhenReady } from './app/core/theme/icon-font';

showIconsWhenReady();

bootstrapApplication(App, appConfig)
  .then(() => import('./app/core/theme/unknown-icons'))
  .then((m) => m.watchUnknownIcons())
  .catch((err) => console.error(err));
