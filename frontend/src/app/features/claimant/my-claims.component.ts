import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { ClaimsApi } from '../../core/claims-api.service';
import { ClaimTableComponent } from '../../shared/claim-table.component';

@Component({
  selector: 'app-my-claims',
  standalone: true,
  imports: [CommonModule, RouterLink, ClaimTableComponent],
  template: `
    <div class="page-head">
      <h2>My claims</h2>
      <a class="button primary" routerLink="/claimant/new">Report an incident</a>
    </div>
    <ng-container *ngIf="claims$ | async as claims; else loading">
      <app-claim-table [claims]="claims" emptyText="You have not lodged any claims yet." />
    </ng-container>
    <ng-template #loading><p class="muted">Loading…</p></ng-template>
  `
})
export class MyClaimsComponent {
  claims$ = inject(ClaimsApi).myClaims();
}
