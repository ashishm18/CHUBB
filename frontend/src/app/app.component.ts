import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';
import { NotificationService } from './core/notification.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <header *ngIf="auth.user$ | async as user">
      <div class="brand">Claims<span>Portal</span></div>
      <nav>
        <ng-container *ngIf="user.role === 'CLAIMANT'">
          <a routerLink="/claimant" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">My claims</a>
          <a routerLink="/claimant/new" routerLinkActive="active">Report incident</a>
        </ng-container>
        <ng-container *ngIf="user.role !== 'CLAIMANT'">
          <a routerLink="/staff" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">Worklist</a>
          <a routerLink="/staff/workload" routerLinkActive="active">Workload</a>
          <a routerLink="/staff/exposure" routerLinkActive="active">Exposure</a>
        </ng-container>
      </nav>
      <div class="right">
        <div class="bell" *ngIf="notifications.feed$ | async as feed">
          <button (click)="toggle()" [attr.aria-expanded]="open" aria-label="Notifications">
            🔔<span class="count" *ngIf="feed.unreadCount">{{ feed.unreadCount }}</span>
          </button>
          <div class="dropdown" *ngIf="open">
            <div class="dropdown-head">
              <strong>Notifications</strong>
              <button class="link" (click)="markAll()" [disabled]="!feed.unreadCount">Mark all read</button>
            </div>
            <p class="muted small" *ngIf="!feed.items.length">Nothing yet.</p>
            <a *ngFor="let n of feed.items" class="note" [class.unread]="!n.read" (click)="go(n.claimId)">
              <span>{{ n.message }}</span><small>{{ n.createdAt | date:'d MMM, HH:mm' }}</small>
            </a>
          </div>
        </div>
        <span class="who">{{ user.displayName }} <small>{{ user.role | titlecase }}</small></span>
        <button class="link" (click)="auth.logout()">Sign out</button>
      </div>
    </header>
    <main><router-outlet /></main>
  `
})
export class AppComponent {
  auth = inject(AuthService);
  notifications = inject(NotificationService);
  private router = inject(Router);
  open = false;

  toggle() { this.open = !this.open; if (this.open) this.notifications.refresh(); }
  markAll() { this.notifications.markAllRead().subscribe(() => this.notifications.refresh()); }
  go(claimId: string) {
    this.open = false;
    this.router.navigate([this.auth.isStaff ? '/staff/claims' : '/claimant/claims', claimId]);
  }
}
