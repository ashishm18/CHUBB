import { Component, Input } from '@angular/core';
import { ClaimStatus } from '../core/models';

const LABELS: Record<ClaimStatus, string> = {
  SUBMITTED: 'Submitted', UNDER_REVIEW: 'Under review', AWAITING_INFO: 'Awaiting info',
  APPROVED: 'Approved', REJECTED: 'Declined', SETTLED: 'Settled', WITHDRAWN: 'Withdrawn'
};

@Component({
  selector: 'app-status-badge',
  standalone: true,
  template: `<span class="badge" [class]="'badge s-' + status">{{ label }}</span>`
})
export class StatusBadgeComponent {
  @Input({ required: true }) status!: ClaimStatus;
  get label() { return LABELS[this.status] ?? this.status; }
}
