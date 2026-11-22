import { bootstrapApplication } from '@angular/platform-browser';
import { registerLocaleData } from '@angular/common';
import localeEsCo from '@angular/common/locales/es-CO';
import { appConfig } from './app/app.config';
import { AppComponent } from './app/app.component';

// Fechas en español de Colombia para el pipe `date:...:'es-CO'` (crisis, agenda).
registerLocaleData(localeEsCo, 'es-CO');

bootstrapApplication(AppComponent, appConfig).catch(err => console.error(err));
