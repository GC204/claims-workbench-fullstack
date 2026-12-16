import { provideHttpClient } from '@angular/common/http';
import { HttpHeaders } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CaseloadPage } from '../../api/models/caseload-page';
import { CaseloadService } from '../../api/services/caseload.service';
import { AdjusterSessionService } from '../../core/adjuster-session.service';
import { ErrorService } from '../../core/error.service';
import { CaseloadStore } from './caseload.store';

describe('CaseloadStore', () => {
  let store: CaseloadStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        CaseloadStore,
        CaseloadService,
        AdjusterSessionService,
        ErrorService,
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(CaseloadStore);
    TestBed.tick();
  });

  afterEach(() => {
    http.verify();
  });

  it('reports loading and then the empty state from the server response', () => {
    expect(store.loading()).toBe(true);
    const request = http.expectOne('/api/v1/adjusters/me/caseload?sort=reported_date_desc&page=0&size=20');
    request.flush(emptyPage(), {
      headers: new HttpHeaders({ ETag: '"caseload-1"' }),
    });

    expect(store.loading()).toBe(false);
    expect(store.isEmpty()).toBe(true);
    expect(store.etag()).toBe('"caseload-1"');
    expect(store.lastUpdated()).toBeInstanceOf(Date);
  });

  it('cancels the previous request when filters change', () => {
    const original = http.expectOne((request) => request.url === '/api/v1/adjusters/me/caseload');
    store.setFilter('market', 'CA');
    TestBed.tick();

    expect(original.cancelled).toBe(true);
    const filtered = http.expectOne((request) => request.params.get('market') === 'CA');
    filtered.flush(emptyPage());

    expect(store.loading()).toBe(false);
    expect(store.filters().market).toBe('CA');
  });

  it('shows the Problem Details message when the caseload request fails', () => {
    const request = http.expectOne((candidate) => candidate.url === '/api/v1/adjusters/me/caseload');
    request.flush({
      type: 'about:blank',
      title: 'Internal Server Error',
      status: 500,
      detail: 'Caseload service unavailable.',
    }, {
      status: 500,
      statusText: 'Internal Server Error',
      headers: new HttpHeaders({ 'Content-Type': 'application/problem+json' }),
    });

    expect(store.loading()).toBe(false);
    expect(store.errorMessage()).toBe('Caseload service unavailable.');
  });

  it('refetches on page activation while keeping existing data visible', () => {
    const initial = http.expectOne((candidate) => candidate.url === '/api/v1/adjusters/me/caseload');
    initial.flush({
      items: [],
      per_currency_totals: [],
      page: {
        page: 0,
        size: 20,
        total_elements: 0,
        total_pages: 0,
      },
    }, {
      headers: new HttpHeaders({ ETag: '"caseload-before-change"' }),
    });

    store.refresh();
    TestBed.tick();

    expect(store.data()).not.toBeNull();
    expect(store.refreshing()).toBe(true);
    const refresh = http.expectOne((candidate) =>
      candidate.url === '/api/v1/adjusters/me/caseload'
      && candidate.headers.get('If-None-Match') === '"caseload-before-change"',
    );
    refresh.flush({
      items: [],
      per_currency_totals: [],
      page: {
        page: 0,
        size: 20,
        total_elements: 0,
        total_pages: 0,
      },
    }, {
      headers: new HttpHeaders({ ETag: '"caseload-after-change"' }),
    });

    expect(store.loading()).toBe(false);
    expect(store.refreshing()).toBe(false);
    expect(store.etag()).toBe('"caseload-after-change"');
  });
});

function emptyPage(): CaseloadPage {
  return {
    items: [],
    per_currency_totals: [],
    page: {
      page: 0,
      size: 20,
      total_elements: 0,
      total_pages: 0,
    },
  };
}
