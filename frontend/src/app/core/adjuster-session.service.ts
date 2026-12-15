import { computed, Injectable, signal } from '@angular/core';
import { Adjuster } from '../api/models/adjuster';

const SESSION_STORAGE_KEY = 'protectyou.demo-adjuster-id';

@Injectable({ providedIn: 'root' })
export class AdjusterSessionService {
  readonly demoAdjusters: readonly Adjuster[] = [
    { id: '00000000-0000-4000-8000-000000000001', name: 'Alex Morgan' },
    { id: '00000000-0000-4000-8000-000000000002', name: 'Jordan Lee' },
    { id: '00000000-0000-4000-8000-000000000003', name: 'Samira Patel' },
  ];

  readonly selectedAdjusterId = signal(this.readStoredAdjusterId());
  readonly selectedAdjuster = computed(
    () => this.demoAdjusters.find(({ id }) => id === this.selectedAdjusterId()) ?? this.demoAdjusters[0],
  );

  selectAdjuster(id: string): void {
    if (!this.demoAdjusters.some((adjuster) => adjuster.id === id)) {
      return;
    }

    this.selectedAdjusterId.set(id);
    sessionStorage.setItem(SESSION_STORAGE_KEY, id);
  }

  private readStoredAdjusterId(): string {
    const storedId = sessionStorage.getItem(SESSION_STORAGE_KEY);
    return this.demoAdjusters.find((adjuster) => adjuster.id === storedId)?.id
      ?? this.demoAdjusters[0].id;
  }
}
