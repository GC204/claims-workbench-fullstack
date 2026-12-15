import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ClaimDetail as ClaimDetailModel } from '../../api/models/claim-detail';
import { ClaimEvent } from '../../api/models/claim-event';
import { ClaimsService } from '../../api/services/claims.service';
import { ErrorService } from '../../core/error.service';
import {
  StatusChangeDialog,
  StatusChangeDialogData,
  StatusChangeDialogResult,
} from './status-change-dialog';
import { forkJoin, Observable, of, Subject } from 'rxjs';
import { catchError, distinctUntilChanged, filter, map, switchMap, finalize } from 'rxjs/operators';

type ClaimLoadResult =
  | {
      detail: ClaimDetailModel;
      etag: string | null;
      events: ClaimEvent[];
    }
  | { error: unknown };

@Component({
  imports: [DatePipe, MatButtonModule, MatCardModule, MatProgressBarModule, RouterLink],
  selector: 'app-claim-detail',
  styleUrl: './claim-detail.scss',
  templateUrl: './claim-detail.html',
})
export class ClaimDetail {
  protected readonly claimId = signal('');
  protected readonly detail = signal<ClaimDetailModel | null>(null);
  protected readonly events = signal<ClaimEvent[]>([]);
  protected readonly etag = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<unknown | null>(null);

  private readonly route = inject(ActivatedRoute);
  private readonly claimsService = inject(ClaimsService);
  private readonly errorService = inject(ErrorService);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);
  private readonly loadRequests = new Subject<string>();

  constructor() {
    this.loadRequests.pipe(
      switchMap((id) => this.load(id)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((result) => {
      if ('error' in result) {
        this.error.set(result.error);
        return;
      }

      this.detail.set(result.detail);
      this.etag.set(result.etag);
      this.events.set(result.events);
      this.error.set(null);
    });

    this.route.paramMap.pipe(
      map((params) => params.get('id')),
      filter((id): id is string => id !== null),
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((id) => {
      this.claimId.set(id);
      this.loadRequests.next(id);
    });
  }

  protected errorMessage(): string {
    const error = this.error();
    return error === null ? '' : this.errorService.messageFor(error);
  }

  protected isStaleVersion(): boolean {
    const error = this.error();
    return (error instanceof HttpErrorResponse && error.status === 412)
      || (error instanceof Error && 'httpStatus' in error && error.httpStatus === 412);
  }

  protected reload(): void {
    const id = this.claimId();
    if (id) {
      this.loadRequests.next(id);
    }
  }

  protected changeStatus(): void {
    const detail = this.detail();
    const etag = this.etag();
    if (!detail || !etag || detail.allowed_next_statuses.length === 0) {
      return;
    }

    const data: StatusChangeDialogData = {
      claimId: detail.claim.id,
      etag,
      allowedNextStatuses: detail.allowed_next_statuses,
    };
    this.dialog.open(StatusChangeDialog, { data, width: 'min(560px, calc(100vw - 32px))' })
      .afterClosed()
      .pipe(
        filter((result): result is StatusChangeDialogResult =>
          result !== undefined && (result.changed === true || result.reload === true),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(() => this.reload());
  }

  private load(id: string): Observable<ClaimLoadResult> {
    this.loading.set(true);
    this.error.set(null);
    return forkJoin({
      detail: this.claimsService.getClaim$Response({ id }),
      events: this.claimsService.getClaimEvents$Response({ id, page: 0, size: 100 }),
    }).pipe(
      map(({ detail, events }) => ({
        detail: detail.body,
        etag: detail.headers.get('ETag'),
        events: events.body.items,
      })),
      catchError((error: unknown) => of({ error })),
      finalize(() => this.loading.set(false)),
    );
  }
}
