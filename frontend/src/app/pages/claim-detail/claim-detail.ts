import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { MatCardModule } from '@angular/material/card';

@Component({
  imports: [MatCardModule],
  selector: 'app-claim-detail',
  template: `
    <section aria-labelledby="claim-title">
      <h1 id="claim-title">Claim details</h1>
      <mat-card>
        <mat-card-content>
          <p>Claim ID: {{ claimId() }}</p>
          <p>Claim details will appear here.</p>
        </mat-card-content>
      </mat-card>
    </section>
  `,
})
export class ClaimDetail {
  private readonly route = inject(ActivatedRoute);
  protected readonly claimId = signal(this.route.snapshot.paramMap.get('id') ?? '');
}
