import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { BehaviorSubject, switchMap, map, catchError, of } from 'rxjs';
import { ClaimsApi } from '../../core/claims-api.service';
import { ClaimSummary, Page } from '../../core/models';
import { ClaimTableComponent } from '../../shared/claim-table.component';

type Tab = 'mine' | 'queue' | 'overdue' | 'all';

interface View { tab: Tab; status: string; market: string; productType: string; claimNumber: string; page: number; }

/** The claims officer's home: their own open work, the unassigned queue, and the team's overdue claims. */
@Component({
  selector: 'app-worklist',
  standalone: true,
  imports: [CommonModule, FormsModule, ClaimTableComponent],
  template: `
    <div class="page-head"><h2>Worklist</h2></div>
    <div class="tabs">
      <button *ngFor="let t of tabs" [class.active]="view.tab === t.id" (click)="set({ tab: t.id, page: 0 })">{{ t.label }}</button>
    </div>
    <div class="filters" *ngIf="view.tab === 'all'">
      <select [(ngModel)]="view.status" (change)="set({ page: 0 })">
        <option value="">Any status</option>
        <option *ngFor="let s of statuses" [value]="s">{{ s.replace('_', ' ') | titlecase }}</option>
      </select>
      <select [(ngModel)]="view.market" (change)="set({ page: 0 })">
        <option value="">Any market</option>
        <option *ngFor="let m of markets" [value]="m">{{ m }}</option>
      </select>
      <select [(ngModel)]="view.productType" (change)="set({ page: 0 })">
        <option value="">Any product</option><option value="MOTOR">Motor</option><option value="PROPERTY">Property</option>
      </select>
      <input placeholder="Claim number" [(ngModel)]="view.claimNumber" (keyup.enter)="set({ page: 0 })">
    </div>
    <ng-container *ngIf="page$ | async as p">
      <app-claim-table [claims]="p.items" [staff]="true" linkBase="/staff/claims" [emptyText]="emptyText" />
      <div class="pager" *ngIf="p.totalPages > 1">
        <button [disabled]="p.page === 0" (click)="set({ page: p.page - 1 })">Previous</button>
        <span>Page {{ p.page + 1 }} of {{ p.totalPages }} · {{ p.totalItems }} claims</span>
        <button [disabled]="p.page + 1 >= p.totalPages" (click)="set({ page: p.page + 1 })">Next</button>
      </div>
    </ng-container>
  `
})
export class WorklistComponent {
  private api = inject(ClaimsApi);

  tabs: { id: Tab; label: string }[] = [
    { id: 'mine', label: 'My open claims' }, { id: 'queue', label: 'Unassigned queue' },
    { id: 'overdue', label: 'Overdue (team)' }, { id: 'all', label: 'All claims' }
  ];
  statuses = ['SUBMITTED', 'UNDER_REVIEW', 'AWAITING_INFO', 'APPROVED', 'REJECTED', 'SETTLED', 'WITHDRAWN'];
  markets = ['AU', 'NZ', 'SG', 'HK', 'MY', 'TH'];

  view: View = { tab: 'mine', status: '', market: '', productType: '', claimNumber: '', page: 0 };
  private view$ = new BehaviorSubject<View>(this.view);

  page$ = this.view$.pipe(switchMap(v => this.fetch(v).pipe(catchError(() => of(this.empty())))));

  get emptyText() {
    return { mine: 'Nothing assigned to you. Pick something up from the queue.', queue: 'The queue is empty.',
      overdue: 'No overdue claims.', all: 'No claims match.' }[this.view.tab];
  }

  set(patch: Partial<View>) {
    this.view = { ...this.view, ...patch };
    this.view$.next(this.view);
  }

  private fetch(v: View) {
    switch (v.tab) {
      case 'queue': return this.api.queue(v.page);
      case 'mine': return this.api.search({ assignee: 'me', openOnly: true, page: v.page });
      case 'overdue': return this.api.search({ overdueOnly: true, page: v.page });
      case 'all': return this.api.search({ status: v.status, market: v.market, productType: v.productType,
        claimNumber: v.claimNumber, page: v.page });
    }
  }

  private empty(): Page<ClaimSummary> { return { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }; }
}
