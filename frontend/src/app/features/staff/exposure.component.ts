import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ClaimsApi } from '../../core/claims-api.service';
import { ClaimStatus } from '../../core/models';

@Component({
  selector: 'app-exposure',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="page-head"><h2>Outstanding liability</h2></div>
    <ng-container *ngIf="exposure$ | async as e">
      <div class="kpis">
        <div class="kpi" *ngFor="let s of statuses"><span>{{ s.replace('_', ' ') | titlecase }}</span><strong>{{ e.claimsByStatus[s] }}</strong></div>
      </div>
      <div class="table-wrap card">
        <table>
          <thead><tr><th>Market</th><th>Product</th><th class="num">Open claims</th><th class="num">Case reserves</th>
            <th class="num">Approved, unpaid</th><th class="num">Total outstanding</th><th class="num">Paid to date</th></tr></thead>
          <tbody>
            <tr *ngFor="let l of e.lines">
              <td>{{ l.market }}</td><td>{{ l.productType | titlecase }}</td>
              <td class="num">{{ l.openClaims }}</td>
              <td class="num">{{ l.outstandingReserve | currency:l.currency:'code':'1.0-0' }}</td>
              <td class="num">{{ l.approvedUnpaid | currency:l.currency:'code':'1.0-0' }} <span class="muted">({{ l.approvedUnpaidClaims }})</span></td>
              <td class="num"><strong>{{ l.totalOutstanding | currency:l.currency:'code':'1.0-0' }}</strong></td>
              <td class="num">{{ l.paidToDate | currency:l.currency:'code':'1.0-0' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="muted small">
        Event-built projection · last event {{ e.asOf ? (e.asOf | date:'d MMM, HH:mm:ss') : 'none' }}
        · {{ e.pendingEvents }} event(s) not yet applied.
        Amounts are in local currency per market; no FX conversion is applied.
      </p>
    </ng-container>
  `
})
export class ExposureComponent {
  statuses: ClaimStatus[] = ['SUBMITTED', 'UNDER_REVIEW', 'AWAITING_INFO', 'APPROVED', 'SETTLED', 'REJECTED', 'WITHDRAWN'];
  exposure$ = inject(ClaimsApi).exposure();
}
