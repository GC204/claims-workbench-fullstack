import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Subject } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { ClaimsService } from '../../api/services/claims.service';
import { ErrorService } from '../../core/error.service';
import {
  StatusChangeDialog,
  StatusChangeDialogData,
} from './status-change-dialog';

describe('StatusChangeDialog', () => {
  const dialogData: StatusChangeDialogData = {
    claimId: '00000000-0000-4000-8000-000000000001',
    etag: '"7"',
    allowedNextStatuses: ['APPROVED', 'REJECTED'],
  };
  const statusResponse = new Subject<never>();
  const updateStatus = vi.fn(() => statusResponse.asObservable());

  beforeEach(async () => {
    updateStatus.mockClear();
    await TestBed.configureTestingModule({
      imports: [StatusChangeDialog],
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: dialogData },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        { provide: ClaimsService, useValue: { updateClaimStatus$Response: updateStatus } },
        ErrorService,
      ],
    }).compileComponents();
  });

  it('shows only allowed statuses and requires a note for REJECTED', () => {
    const fixture = TestBed.createComponent(StatusChangeDialog);
    fixture.detectChanges();
    const dialog = fixture.componentInstance;

    expect(dialog.allowedStatuses).toEqual(['APPROVED', 'REJECTED']);
    dialog.selectTargetStatus('CLOSED');
    expect(dialog.canSubmit()).toBe(false);

    dialog.selectTargetStatus('REJECTED');
    dialog.setConfirmed(true);
    expect(dialog.canSubmit()).toBe(false);
    dialog.setNoteValue('Not covered by the policy.');
    expect(dialog.canSubmit()).toBe(true);
  });

  it('sends only once after a double submit and preserves the exact ETag', () => {
    const fixture = TestBed.createComponent(StatusChangeDialog);
    fixture.detectChanges();
    const dialog = fixture.componentInstance;
    dialog.selectTargetStatus('APPROVED');
    dialog.setConfirmed(true);

    dialog.submit();
    dialog.submit();

    expect(updateStatus).toHaveBeenCalledTimes(1);
    expect(updateStatus).toHaveBeenCalledWith(expect.objectContaining({
      'If-Match': '"7"',
      id: dialogData.claimId,
    }));
  });
});
