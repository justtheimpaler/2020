import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withXsrfConfiguration } from '@angular/common/http';
import { App } from './app/app';

bootstrapApplication(App, {
  providers: [provideHttpClient(withXsrfConfiguration({
    cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN'
  }))]
}).catch(error => console.error('Unable to start 20/20', error));