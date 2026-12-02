import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { errorMessage } from '../../core/claims-api.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule],
  template: `
    <div class="login">
      <div class="card">
        <h1>Claims Portal</h1>
        <p class="muted">Sign in to report and track claims, or manage your claims workload.</p>
        <form [formGroup]="form" (ngSubmit)="submit()">
          <label>Username <input formControlName="username" autocomplete="username"></label>
          <label>Password <input type="password" formControlName="password" autocomplete="current-password"></label>
          <p class="error" *ngIf="error">{{ error }}</p>
          <button class="primary" type="submit" [disabled]="form.invalid || busy">Sign in</button>
        </form>
        <div class="demo">
          <p class="muted small">Demo accounts (password <code>password</code>):</p>
          <div class="chips">
            <button type="button" *ngFor="let d of demo" (click)="quick(d.u)">{{ d.u }} <span>{{ d.r }}</span></button>
          </div>
        </div>
      </div>
    </div>
  `
})
export class LoginComponent {
  private fb = inject(FormBuilder);
  private auth = inject(AuthService);
  private router = inject(Router);

  demo = [
    { u: 'alice', r: 'claimant' }, { u: 'ben', r: 'claimant' }, { u: 'chen', r: 'claimant' },
    { u: 'hannah', r: 'handler' }, { u: 'henry', r: 'handler' }, { u: 'maria', r: 'manager' }
  ];
  form = this.fb.nonNullable.group({ username: ['', Validators.required], password: ['', Validators.required] });
  error = '';
  busy = false;

  quick(u: string) { this.form.setValue({ username: u, password: 'password' }); this.submit(); }

  submit() {
    if (this.form.invalid) return;
    this.busy = true; this.error = '';
    const { username, password } = this.form.getRawValue();
    this.auth.login(username, password).subscribe({
      next: () => this.router.navigateByUrl(this.auth.homeUrl()),
      error: e => { this.error = errorMessage(e); this.busy = false; }
    });
  }
}
