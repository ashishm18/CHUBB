import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClaimsApi, errorMessage } from '../../core/claims-api.service';
import { NotificationService } from '../../core/notification.service';
import { Policy } from '../../core/models';

@Component({
  selector: 'app-new-claim',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  template: `
    <a routerLink="/claimant" class="back">← My claims</a>
    <h2>Report an incident</h2>
    <form class="card form" [formGroup]="form" (ngSubmit)="submit()">
      <label>Policy
        <select formControlName="policyId">
          <option value="" disabled>Select a policy</option>
          <option *ngFor="let p of policies" [value]="p.id">
            {{ p.policyNumber }} — {{ p.productType | titlecase }} — {{ p.insuredItem }}
          </option>
        </select>
      </label>
      <p class="muted small" *ngIf="selected as p">
        Cover up to {{ p.coverageLimit | currency:p.currency:'code':'1.0-0' }}, excess {{ p.excess | currency:p.currency:'code':'1.0-0' }}.
        Policy period {{ p.startDate | date }} – {{ p.endDate | date }}.
      </p>
      <div class="row">
        <label>Date of incident <input type="date" formControlName="incidentDate" [max]="today"></label>
        <label>Estimated loss <input type="number" min="1" step="0.01" formControlName="estimatedLoss"></label>
      </div>
      <label>Where did it happen? <input formControlName="incidentLocation" maxlength="300"></label>
      <label>What happened?
        <textarea rows="5" formControlName="description" maxlength="4000"
          placeholder="Describe the incident, any damage, and anyone else involved (min 10 characters)"></textarea>
      </label>
      <p class="error" *ngIf="error">{{ error }}</p>
      <div class="actions">
        <button class="primary" type="submit" [disabled]="form.invalid || busy">{{ busy ? 'Submitting…' : 'Submit claim' }}</button>
      </div>
    </form>
  `
})
export class NewClaimComponent {
  private api = inject(ClaimsApi);
  private router = inject(Router);
  private notifications = inject(NotificationService);
  private fb = inject(FormBuilder);

  today = new Date().toISOString().slice(0, 10);
  policies: Policy[] = [];
  error = '';
  busy = false;

  form = this.fb.nonNullable.group({
    policyId: ['', Validators.required],
    incidentDate: [this.today, Validators.required],
    estimatedLoss: [null as number | null, [Validators.required, Validators.min(1)]],
    incidentLocation: ['', [Validators.required, Validators.maxLength(300)]],
    description: ['', [Validators.required, Validators.minLength(10), Validators.maxLength(4000)]]
  });

  constructor() {
    this.api.myPolicies().subscribe(p => this.policies = p);
  }

  get selected(): Policy | undefined {
    return this.policies.find(p => p.id === this.form.controls.policyId.value);
  }

  submit() {
    if (this.form.invalid) return;
    this.busy = true; this.error = '';
    const v = this.form.getRawValue();
    this.api.submit({ ...v, estimatedLoss: Number(v.estimatedLoss) }).subscribe({
      next: claim => {
        this.notifications.refreshSoon();
        this.router.navigate(['/claimant/claims', claim.summary.id]);
      },
      error: e => { this.error = errorMessage(e); this.busy = false; }
    });
  }
}
