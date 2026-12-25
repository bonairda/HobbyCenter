import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { shareReadsInterceptor } from './share-reads';

describe('shareReadsInterceptor', () => {
  function setup() {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([shareReadsInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    const http = TestBed.inject(HttpClient);
    const server = TestBed.inject(HttpTestingController);
    // Lo recordado vive en el módulo: una escritura de administración lo borra entre pruebas
    http.post('/api/v1/admin/x', {}).subscribe();
    server.expectOne('/api/v1/admin/x').flush({});
    return { http, server };
  }
  const HOBBY = '/api/v1/hobbies/tcg/tracking-states';

  it('no vuelve a pedir cómo es un hobby, aunque se guarde algo de la colección', () => {
    const { http, server } = setup();
    http.get(HOBBY).subscribe();
    server.expectOne(HOBBY).flush(['a']);
    http.patch('/api/v1/me/items/1', {}).subscribe();
    server.expectOne('/api/v1/me/items/1').flush({});
    let again: unknown;
    http.get(HOBBY).subscribe((r) => (again = r));
    server.expectNone(HOBBY);
    expect(again).toEqual(['a']);
  });

  it('lo vuelve a pedir si se cambia algo en administración', () => {
    const { http, server } = setup();
    http.get(HOBBY).subscribe();
    server.expectOne(HOBBY).flush([]);
    http.put('/api/v1/admin/hobbies/1', {}).subscribe();
    server.expectOne('/api/v1/admin/hobbies/1').flush({});
    http.get(HOBBY).subscribe();
    server.expectOne(HOBBY).flush([]);
    server.verify();
  });

  it('lo de cada persona se pide siempre', () => {
    const { http, server } = setup();
    for (let i = 0; i < 2; i++) {
      http.get('/api/v1/me/items/stats').subscribe();
      server.expectOne('/api/v1/me/items/stats').flush({});
    }
    server.verify();
  });
});
