import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { ClaimSummary } from '../core/models';
import { StatusBadgeComponent } from './status-badge.component';

/** Presentational list used by both claimant and staff screens; columns toggle per audience. */
@Component({
  selector: 'app-claim-table',
  standalone: true,
  imports: [CommonModule, RouterLink, StatusBadgeComponent],
  template: `
    <div class="table-wrap" *ngIf="claims.length; else empty">
      <table>
        <thead><tr>
          <th>Claim</th><th>Status</th><th>Product</th>
          <th *ngIf="staff">Claimant</th><th *ngIf="staff">Handler</th>
          <th>Lodged</th><th *ngIf="staff">SLA due</th>
          <th class="num">{{ staff ? 'Reserve' : 'Estimate' }}</th>
        </tr></thead>
        <tbody>
          <tr *ngFor="let c of claims" [class.overdue]="c.overdue">
            <td><a [routerLink]="[linkBase, c.id]">{{ c.claimNumber }}</a></td>
            <td><app-status-badge [status]="c.status" /></td>
            <td>{{ c.productType | titlecase }} · {{ c.market }}</td>
            <td *ngIf="staff">{{ c.claimantName }}</td>
            <td *ngIf="staff">{{ c.assignedHandlerName || '—' }}</td>
            <td>{{ c.submittedAt | date:'d MMM y' }}</td>
            <td *ngIf="staff">
              {{ c.slaDueAt | date:'d MMM, HH:mm' }}
              <span class="pill danger" *ngIf="c.overdue">Overdue</span>
            </td>
            <td class="num">{{ (staff ? c.reserveAmount : c.estimatedLoss) | currency:c.currency:'code':'1.0-0' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <ng-template #empty><p class="muted">{{ emptyText }}</p></ng-template>
  `
})
export class ClaimTableComponent {
  @Input() claims: ClaimSummary[] = [];
  @Input() staff = false;
  @Input() linkBase = '/claimant/claims';
  @Input() emptyText = 'No claims.';
}
