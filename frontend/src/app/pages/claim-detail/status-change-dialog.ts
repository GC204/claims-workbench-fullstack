import { Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogContent,
  MatDialogRef,
  MatDialogTitle,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectChange, MatSelectModule } from '@angular/material/select';
import { EMPTY } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { ClaimsService } from '../../api/services/claims.service';
import { ClaimStatus } from '../../api/models/claim-status';
import { ClaimStatusChangeRequest } from '../../api/models/claim-status-change-request';
import { UpdateClaimStatus$Params } from '../../api/fn/claims/update-claim-status';
import { ErrorService } from '../../core/error.service';

export interface StatusChangeDialogData {
  claimId: string;
  etag: string;
  allowedNextStatuses: ClaimStatus[];
}

export interface StatusChangeDialogResult {
  changed?: boolean;
  reload?: boolean;
}

@Component({
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatDialogActions,
    MatDialogContent,
    MatDialogTitle,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
  ],
  selector: 'app-status-change-dialog',
  styleUrl: './status-change-dialog.scss',
  templateUrl: './status-change-dialog.html',
})
export class StatusChangeDialog {
  protected readonly data = inject<StatusChangeDialogData>(MAT_DIALOG_DATA);
  readonly allowedStatuses: readonly ClaimStatus[] = this.data.allowedNextStatuses;
  protected readonly targetStatus = signal<ClaimStatus | null>(null);
  protected readonly note = signal('');
  protected readonly confirmed = signal(false);
  protected readonly submitting = signal(false);
  protected readonly error = signal<unknown | null>(null);
  readonly canSubmit = computed(() => {
    const status = this.targetStatus();
    return status !== null
      && this.allowedStatuses.includes(status)
      && (status !== 'REJECTED' || this.note().trim().length > 0)
      && this.confirmed()
      && !this.submitting();
  });

  private readonly claimsService = inject(ClaimsService);
  private readonly errorService = inject(ErrorService);
  protected readonly dialogRef = inject(
    MatDialogRef<StatusChangeDialog, StatusChangeDialogResult>,
  );

  protected setTargetStatus(event: MatSelectChange): void {
    this.selectTargetStatus(event.value);
  }

  selectTargetStatus(value: string): void {
    const status = this.allowedStatuses.find((candidate) => candidate === value) ?? null;
    this.targetStatus.set(status);
    this.confirmed.set(false);
    this.error.set(null);
  }

  protected setNote(event: Event): void {
    if (event.target instanceof HTMLTextAreaElement) {
      this.setNoteValue(event.target.value);
    }
  }

  setNoteValue(value: string): void {
    this.note.set(value);
  }

  setConfirmed(value: boolean): void {
    this.confirmed.set(value);
  }

  protected messageForError(): string {
    const error = this.error();
    return error === null ? '' : this.errorService.messageFor(error);
  }

  protected isStaleVersion(): boolean {
    const error = this.error();
    return (error instanceof HttpErrorResponse && error.status === 412)
      || (error instanceof Error && 'httpStatus' in error && error.httpStatus === 412);
  }

  protected reload(): void {
    this.dialogRef.close({ reload: true });
  }

  submit(): void {
    const status = this.targetStatus();
    if (!this.canSubmit() || status === null) {
      return;
    }

    const note = this.note().trim();
    const body: ClaimStatusChangeRequest = {
      status,
      ...(note ? { note } : {}),
    };
    const params: UpdateClaimStatus$Params = {
      id: this.data.claimId,
      'If-Match': this.data.etag,
      'Idempotency-Key': globalThis.crypto.randomUUID(),
      body,
    };

    this.submitting.set(true);
    this.error.set(null);
    this.claimsService.updateClaimStatus$Response(params).pipe(
      catchError((error: unknown) => {
        this.submitting.set(false);
        this.error.set(error);
        return EMPTY;
      }),
    ).subscribe(() => {
      this.dialogRef.close({ changed: true });
    });
  }
}
