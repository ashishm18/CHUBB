import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ClaimsApi } from '../../core/claims-api.service';

@Component({
  selector: 'app-workload',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="page-head"><h2>Team workload</h2></div>
    <ng-container *ngIf="workload$ | async as w">
      <div class="kpis">
        <div class="kpi"><span>Open claims</span><strong>{{ w.totalOpen }}</strong></div>
        <div class="kpi" [class.warn]="w.totalOverdue"><span>Overdue</span><strong>{{ w.totalOverdue }}</strong></div>
        <div class="kpi"><span>Unassigned</span><strong>{{ w.unassigned }}</strong></div>
        <div class="kpi" [class.warn]="w.unassignedOverdue"><span>Unassigned &amp; overdue</span><strong>{{ w.unassignedOverdue }}</strong></div>
      </div>
      <div class="table-wrap card">
        <table>
          <thead>
            <tr><th>Officer</th><th>Team</th><th class="num">Open</th><th class="num">In review</th>
              <th class="num">Awaiting info</th><th class="num">To pay</th><th class="num">Overdue</th>
              <th class="num">Oldest (days)</th><th class="num">Closed 30d</th><th class="num">Avg cycle (days)</th>
              <th class="num">Paid rate</th></tr>
          </thead>
          <tbody>
            <tr *ngFor="let h of w.handlers">
              <td>{{ h.name }} <span class="pill" *ngIf="h.role === 'MANAGER'">manager</span></td>
              <td>{{ h.team }}</td>
              <td class="num">{{ h.open }}</td><td class="num">{{ h.underReview }}</td>
              <td class="num">{{ h.awaitingInfo }}</td><td class="num">{{ h.approvedAwaitingPayment }}</td>
              <td class="num" [class.danger-text]="h.overdue">{{ h.overdue }}</td>
              <td class="num">{{ h.oldestOpenDays ?? '—' }}</td>
              <td class="num">{{ h.closedLast30Days }}</td>
              <td class="num">{{ h.avgCycleDays ?? '—' }}</td>
              <td class="num">{{ h.approvalRate === null ? '—' : (h.approvalRate | percent) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="muted small">Live from the claims database · generated {{ w.generatedAt | date:'HH:mm:ss' }}</p>
    </ng-container>
  `
})
export class WorkloadComponent {
  workload$ = inject(ClaimsApi).workload();
}
