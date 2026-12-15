import { Component } from '@angular/core';
import { MatCardModule } from '@angular/material/card';

@Component({
  imports: [MatCardModule],
  selector: 'app-caseload',
  template: `
    <section aria-labelledby="caseload-title">
      <h1 id="caseload-title">Caseload</h1>
      <mat-card>
        <mat-card-content>
          <p>Your assigned claims will appear here.</p>
        </mat-card-content>
      </mat-card>
    </section>
  `,
})
export class Caseload {}
