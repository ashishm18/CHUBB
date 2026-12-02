import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ClaimsApi, errorMessage } from '../../core/claims-api.service';
import { AuthService } from '../../core/auth.service';
import { NotificationService } from '../../core/notification.service';
import { ClaimAction, ClaimDetail, Handler } from '../../core/models';
import { StatusBadgeComponent } from '../../shared/status-badge.component';

type FormKind = 'text' | 'amount' | 'note' | 'reference' | 'handler' | 'confirm';

interface ActionDef { label: string; kind: FormKind; prompt: string; tone?: 'primary' | 'danger'; }

/** How each server-permitted action is presented. Which ones appear is decided by the API (allowedActions). */
const ACTIONS: Record<ClaimAction, ActionDef> = {
  ASSIGN_TO_ME:   { label: 'Pick up claim', kind: 'confirm', prompt: 'Assign this claim to yourself and start review?', tone: 'primary' },
  REASSIGN:       { label: 'Reassign', kind: 'handler', prompt: 'Assign to' },
  REQUEST_INFO:   { label: 'Request information', kind: 'text', prompt: 'What do you need from the claimant?' },
  PROVIDE_INFO:   { label: 'Respond to request', kind: 'text', prompt: 'Your response', tone: 'primary' },
  ADD_NOTE:       { label: 'Add note', kind: 'note', prompt: 'Note' },
  UPDATE_RESERVE: { label: 'Update reserve', kind: 'amount', prompt: 'New reserve amount' },
  APPROVE:        { label: 'Approve', kind: 'amount', prompt: 'Amount to approve', tone: 'primary' },
  REJECT:         { label: 'Decline', kind: 'text', prompt: 'Reason for declining (shown to the claimant)', tone: 'danger' },
  SETTLE:         { label: 'Record payment', kind: 'reference', prompt: 'Payment reference', tone: 'primary' },
  WITHDRAW:       { label: 'Withdraw claim', kind: 'text', prompt: 'Why are you withdrawing this claim?', tone: 'danger' }
};

const ORDER: ClaimAction[] = ['ASSIGN_TO_ME', 'PROVIDE_INFO', 'APPROVE', 'SETTLE', 'REQUEST_INFO', 'UPDATE_RESERVE',
  'REJECT', 'REASSIGN', 'ADD_NOTE', 'WITHDRAW'];

@Component({
  selector: 'app-claim-detail',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, StatusBadgeComponent],
  template: `
    <a [routerLink]="backLink" class="back">← Back</a>
    <p class="error" *ngIf="loadError">{{ loadError }}</p>

    <ng-container *ngIf="claim as c">
      <div class="page-head">
        <div>
          <h2>{{ c.summary.claimNumber }} <app-status-badge [status]="c.summary.status" /></h2>
          <p class="muted">
            {{ c.summary.productType | titlecase }} · {{ c.summary.market }} · lodged {{ c.summary.submittedAt | date:'d MMM y, HH:mm' }}
            <ng-container *ngIf="staff"> · by {{ c.summary.claimantName }}</ng-container>
          </p>
        </div>
        <span class="pill danger" *ngIf="c.summary.overdue">Overdue — SLA was {{ c.summary.slaDueAt | date:'d MMM, HH:mm' }}</span>
      </div>

      <div class="banner" *ngIf="c.summary.status === 'AWAITING_INFO' && !staff">
        We need more information from you. See the latest request below and respond.
      </div>

      <div class="grid-2">
        <section class="card">
          <h3>Incident</h3>
          <dl>
            <dt>Date</dt><dd>{{ c.summary.incidentDate | date:'d MMM y' }}</dd>
            <dt>Location</dt><dd>{{ c.incidentLocation }}</dd>
            <dt>Description</dt><dd class="pre">{{ c.description }}</dd>
          </dl>
          <h3>Policy</h3>
          <dl>
            <dt>Number</dt><dd>{{ c.policy.policyNumber }}</dd>
            <dt>Insured</dt><dd>{{ c.policy.insuredItem }}</dd>
            <dt>Cover limit</dt><dd>{{ c.policy.coverageLimit | currency:c.summary.currency:'code':'1.0-0' }}</dd>
            <dt>Excess</dt><dd>{{ c.policy.excess | currency:c.summary.currency:'code':'1.0-0' }}</dd>
          </dl>
        </section>

        <section class="card">
          <h3>Financials</h3>
          <dl>
            <dt>Claimed estimate</dt><dd>{{ c.summary.estimatedLoss | currency:c.summary.currency:'code' }}</dd>
            <ng-container *ngIf="staff">
              <dt>Case reserve</dt><dd>{{ c.summary.reserveAmount | currency:c.summary.currency:'code' }}</dd>
            </ng-container>
            <dt>Approved</dt><dd>{{ (c.summary.approvedAmount | currency:c.summary.currency:'code') || '—' }}</dd>
            <dt>Paid</dt><dd>{{ (c.paidAmount | currency:c.summary.currency:'code') || '—' }}
              <span class="muted" *ngIf="c.paymentReference">({{ c.paymentReference }})</span></dd>
            <ng-container *ngIf="c.decisionReason"><dt>Decision note</dt><dd>{{ c.decisionReason }}</dd></ng-container>
            <ng-container *ngIf="staff"><dt>Handler</dt><dd>{{ c.summary.assignedHandlerName || 'Unassigned' }}</dd></ng-container>
          </dl>

          <h3>Actions</h3>
          <p class="muted small" *ngIf="!actions.length">No actions available to you on this claim.</p>
          <div class="action-buttons">
            <button *ngFor="let a of actions" [class]="ACTIONS[a].tone || ''" [class.active]="active === a"
                    (click)="open(a)" [disabled]="busy">{{ ACTIONS[a].label }}</button>
          </div>

          <form *ngIf="active as a" class="action-form" (ngSubmit)="run(a)">
            <label>{{ ACTIONS[a].prompt }}
              <ng-container [ngSwitch]="ACTIONS[a].kind">
                <textarea *ngSwitchCase="'text'" rows="3" name="text" [(ngModel)]="text" required></textarea>
                <ng-container *ngSwitchCase="'note'">
                  <textarea rows="3" name="text" [(ngModel)]="text" required></textarea>
                  <span class="check"><input type="checkbox" name="internal" [(ngModel)]="internal"> Internal (hidden from claimant)</span>
                </ng-container>
                <ng-container *ngSwitchCase="'amount'">
                  <input type="number" step="0.01" min="0" name="amount" [(ngModel)]="amount" required>
                  <input name="text" [(ngModel)]="text" placeholder="Reason / note (optional)">
                </ng-container>
                <input *ngSwitchCase="'reference'" name="text" [(ngModel)]="text" required>
                <select *ngSwitchCase="'handler'" name="handler" [(ngModel)]="handlerId" required>
                  <option *ngFor="let h of handlers$ | async" [value]="h.id">{{ h.displayName }} — {{ h.team }}</option>
                </select>
              </ng-container>
            </label>
            <div class="actions">
              <button type="button" (click)="active = null">Cancel</button>
              <button type="submit" [class]="ACTIONS[a].tone || 'primary'" [disabled]="busy">Confirm</button>
            </div>
          </form>
          <p class="error" *ngIf="actionError">{{ actionError }}</p>
        </section>
      </div>

      <section class="card">
        <h3>Timeline</h3>
        <ol class="timeline">
          <li *ngFor="let e of c.activities" [class.internal]="e.internal">
            <div class="when">{{ e.createdAt | date:'d MMM, HH:mm' }}</div>
            <div>
              <strong>{{ e.type.replace('_', ' ') | titlecase }}</strong>
              <span class="muted"> · {{ e.actorName }}</span>
              <span class="pill" *ngIf="e.internal">internal</span>
              <div class="pre" *ngIf="e.message">{{ e.message }}</div>
            </div>
          </li>
        </ol>
      </section>
    </ng-container>
  `
})
export class ClaimDetailComponent {
  private api = inject(ClaimsApi);
  private auth = inject(AuthService);
  private notifications = inject(NotificationService);
  private route = inject(ActivatedRoute);
  private id = '';

  readonly ACTIONS = ACTIONS;
  staff = this.auth.isStaff;
  backLink = this.staff ? '/staff' : '/claimant';
  claim: ClaimDetail | null = null;
  loadError = '';
  actionError = '';
  busy = false;

  active: ClaimAction | null = null;
  text = '';
  amount: number | null = null;
  internal = true;
  handlerId = '';
  handlers$?: Observable<Handler[]>;

  constructor() {
    // Subscribe (not snapshot) so following a notification link to another claim reloads the view.
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.id = p.get('id')!;
      this.claim = null;
      this.active = null;
      this.load();
    });
  }

  get actions(): ClaimAction[] {
    return ORDER.filter(a => this.claim?.allowedActions.includes(a));
  }

  load() {
    this.api.get(this.id).subscribe({ next: c => this.claim = c, error: e => this.loadError = errorMessage(e) });
  }

  open(a: ClaimAction) {
    this.actionError = '';
    this.text = '';
    this.amount = a === 'APPROVE' ? (this.claim?.summary.reserveAmount ?? null) : a === 'UPDATE_RESERVE' ? this.claim?.summary.reserveAmount ?? null : null;
    if (a === 'REASSIGN') this.handlers$ = this.api.handlers();
    this.active = a;
  }

  run(a: ClaimAction) {
    const id = this.id;
    const calls: Record<ClaimAction, () => Observable<ClaimDetail>> = {
      ASSIGN_TO_ME: () => this.api.assign(id),
      REASSIGN: () => this.api.assign(id, this.handlerId),
      REQUEST_INFO: () => this.api.requestInfo(id, this.text),
      PROVIDE_INFO: () => this.api.provideInfo(id, this.text),
      ADD_NOTE: () => this.api.addNote(id, this.text, this.internal),
      UPDATE_RESERVE: () => this.api.updateReserve(id, Number(this.amount), this.text),
      APPROVE: () => this.api.approve(id, Number(this.amount), this.text),
      REJECT: () => this.api.reject(id, this.text),
      SETTLE: () => this.api.settle(id, this.text),
      WITHDRAW: () => this.api.withdraw(id, this.text)
    };
    this.busy = true;
    this.actionError = '';
    calls[a]().subscribe({
      next: c => { this.claim = c; this.active = null; this.busy = false; this.notifications.refreshSoon(); },
      error: e => {
        this.actionError = errorMessage(e);
        this.busy = false;
        if (e?.status === 409 || e?.status === 422) this.load();   // someone else changed it: show current state
      }
    });
  }
}
