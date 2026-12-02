import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, Subject, catchError, of, shareReplay, startWith, switchMap, timer, merge, filter } from 'rxjs';
import { NotificationFeed } from './models';
import { AuthService } from './auth.service';

/**
 * Notifications are produced asynchronously (outbox -> Kafka -> consumer), so the UI polls.
 * One shared poll per tab (shareReplay); a manual refresh() fires immediately after the user acts.
 * Upgrade path: Server-Sent Events from the notification consumer - same component contract.
 */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private refresh$ = new Subject<void>();

  readonly feed$: Observable<NotificationFeed> = this.auth.user$.pipe(
    switchMap(user => !user ? of({ unreadCount: 0, items: [] }) :
      merge(timer(0, 10000), this.refresh$).pipe(
        switchMap(() => this.http.get<NotificationFeed>('/api/notifications').pipe(
          catchError(() => of(null)))),
        filter((f): f is NotificationFeed => f !== null))),
    startWith({ unreadCount: 0, items: [] }),
    shareReplay({ bufferSize: 1, refCount: true }));

  /** Ask for a fresh feed shortly after a command, giving the relay time to publish. */
  refreshSoon(): void { setTimeout(() => this.refresh$.next(), 1500); }
  refresh(): void { this.refresh$.next(); }

  markAllRead(): Observable<void> {
    return this.http.post<void>('/api/notifications/read-all', {});
  }
}
