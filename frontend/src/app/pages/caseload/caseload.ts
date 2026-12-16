import { DatePipe } from '@angular/common';
import { Component, inject, OnInit } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectChange, MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { Router } from '@angular/router';
import { CLAIM_STATUS } from '../../api/models/claim-status-array';
import { ClaimStatus } from '../../api/models/claim-status';
import { CLAIM_TYPE } from '../../api/models/claim-type-array';
import { ClaimType } from '../../api/models/claim-type';
import { CaseloadItem } from '../../api/models/caseload-item';
import { GetCaseload$Params } from '../../api/fn/caseload/get-caseload';
import { CaseloadStore } from './caseload.store';

type CaseloadFlag = NonNullable<GetCaseload$Params['flag']>;
type CaseloadSort = NonNullable<GetCaseload$Params['sort']>;

const REPORTED_AGED_DAYS = 7;
const AWAITING_REPAIRER_AGED_DAYS = 3;
const CASELOAD_FLAGS: readonly CaseloadFlag[] = [
  'EXPOSURE_BREACH',
  'AWAITING_REPAIRER_AGED',
  'REPORTED_AGED',
];
const CASELOAD_SORTS: readonly CaseloadSort[] = [
  'reported_date_desc',
  'reported_date_asc',
  'exposure_desc',
  'awaiting_repairer_age_desc',
];

@Component({
  imports: [
    DatePipe,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTableModule,
  ],
  providers: [CaseloadStore],
  selector: 'app-caseload',
  styleUrl: './caseload.scss',
  templateUrl: './caseload.html',
})
export class Caseload implements OnInit {
  protected readonly store = inject(CaseloadStore);
  protected readonly statuses = CLAIM_STATUS;
  protected readonly types = CLAIM_TYPE;
  protected readonly flags = CASELOAD_FLAGS;
  protected readonly sorts = CASELOAD_SORTS;
  protected readonly columns = [
    'claimant',
    'type',
    'market',
    'status',
    'daysOpen',
    'outstanding',
    'breach',
    'agedFlags',
  ];

  private readonly router = inject(Router);

  ngOnInit(): void {
    this.store.refresh();
  }

  protected setStatus(event: MatSelectChange): void {
    const status = CLAIM_STATUS.find((value) => value === event.value);
    this.store.setFilter('status', status);
  }

  protected setType(event: MatSelectChange): void {
    const type = CLAIM_TYPE.find((value) => value === event.value);
    this.store.setFilter('type', type);
  }

  protected setFlag(event: MatSelectChange): void {
    const flag = CASELOAD_FLAGS.find((value) => value === event.value);
    this.store.setFilter('flag', flag);
  }

  protected setSort(event: MatSelectChange): void {
    const sort = CASELOAD_SORTS.find((value) => value === event.value);
    if (sort) {
      this.store.setFilter('sort', sort);
    }
  }

  protected setMarket(event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      this.store.setFilter('market', event.target.value || undefined);
    }
  }

  protected setCurrency(event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      const currency = event.target.value.trim().toUpperCase();
      this.store.setFilter('currency', currency || undefined);
    }
  }

  protected setPage(event: PageEvent): void {
    this.store.setPage(event.pageIndex, event.pageSize);
  }

  protected openClaim(item: CaseloadItem): void {
    void this.router.navigate(['/claims', item.id]);
  }

  protected isReportedAged(item: CaseloadItem): boolean {
    return item.sla.days_since_reported >= REPORTED_AGED_DAYS;
  }

  protected isAwaitingRepairerAged(item: CaseloadItem): boolean {
    return item.status === 'AWAITING_REPAIRER'
      && item.sla.awaiting_repairer_age >= AWAITING_REPAIRER_AGED_DAYS;
  }

  protected statusLabel(status: ClaimStatus): string {
    return status.replaceAll('_', ' ');
  }

  protected typeLabel(type: ClaimType): string {
    return type;
  }
}
