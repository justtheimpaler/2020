import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { App } from './app/app';
import { activeTeamInterceptor } from './app/team-context';

bootstrapApplication(App, {
  providers: [provideHttpClient(withInterceptors([activeTeamInterceptor]), withXsrfConfiguration({
    cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN'
  }))]
}).catch(error => console.error('Unable to start 20/20', error));