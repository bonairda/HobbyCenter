import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { showIconsWhenReady } from './app/core/theme/icon-font';

showIconsWhenReady();

bootstrapApplication(App, appConfig).catch((err) => console.error(err));
