import { HttpErrorResponse } from '@angular/common/http';
import { computed, effect, Injectable, signal, untracked } from '@angular/core';
import { CaseloadService } from '../../api/services/caseload.service';
import { GetCaseload$Params } from '../../api/fn/caseload/get-caseload';
import { CaseloadPage } from '../../api/models/caseload-page';
import { AdjusterSessionService } from '../../core/adjuster-session.service';
import { ErrorService } from '../../core/error.service';

type CaseloadFilters = Omit<GetCaseload$Params, 'If-None-Match'>;

@Injectable()
export class CaseloadStore {
  readonly filters = signal<CaseloadFilters>({
    page: 0,
    size: 20,
    sort: 'reported_date_desc',
  });
  readonly data = signal<CaseloadPage | null>(null);
  readonly loading = signal(false);
  readonly refreshing = computed(() => this.loading() && this.data() !== null);
  readonly error = signal<unknown | null>(null);
  readonly lastUpdated = signal<Date | null>(null);
  readonly etag = signal<string | null>(null);
  readonly items = computed(() => this.data()?.items ?? []);
  readonly isEmpty = computed(
    () => !this.loading() && !this.error() && this.data() !== null && this.items().length === 0,
  );
  readonly errorMessage = computed(() => {
    const error = this.error();
    return error === null ? '' : this.errorService.messageFor(error);
  });

  private readonly refreshSequence = signal(0);

  constructor(
    private readonly caseloadService: CaseloadService,
    private readonly adjusterSession: AdjusterSessionService,
    private readonly errorService: ErrorService,
  ) {
    effect((onCleanup) => {
      const filters = this.filters();
      this.adjusterSession.selectedAdjusterId();
      this.refreshSequence();

      this.loading.set(true);
      this.error.set(null);
      const etag = untracked(() => this.etag());
      const subscription = this.caseloadService.getCaseload$Response({
        ...filters,
        'If-None-Match': etag ?? undefined,
      }).subscribe({
        next: (response) => {
          this.data.set(response.body);
          this.etag.set(response.headers.get('ETag'));
          this.lastUpdated.set(new Date());
          this.loading.set(false);
          this.error.set(null);
        },
        error: (error: unknown) => {
          this.loading.set(false);
          if (error instanceof HttpErrorResponse && error.status === 304 && this.data() !== null) {
            this.lastUpdated.set(new Date());
            this.error.set(null);
            return;
          }
          this.error.set(error);
        },
      });

      onCleanup(() => subscription.unsubscribe());
    });
  }

  setFilter<K extends keyof CaseloadFilters>(key: K, value: CaseloadFilters[K]): void {
    this.filters.update((current) => ({
      ...current,
      [key]: value,
      ...(key === 'page' ? {} : { page: 0 }),
    }));
  }

  setPage(pageIndex: number, pageSize: number): void {
    this.filters.update((current) => ({
      ...current,
      page: pageIndex,
      size: pageSize,
    }));
  }

  refresh(): void {
    this.refreshSequence.update((sequence) => sequence + 1);
  }
}
