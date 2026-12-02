import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { BehaviorSubject, Observable, map, tap } from 'rxjs';
import { LoginResponse, Role, User } from './models';

const STORAGE_KEY = 'claims.session';

interface Session { token: string; expiresAt: string; user: User; }

/**
 * Holds the JWT and the current user. sessionStorage (not localStorage) so a session ends with the tab.
 * The role here only drives navigation/UX; every permission is enforced again by the API.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);
  private router = inject(Router);
  private session$ = new BehaviorSubject<Session | null>(this.restore());

  readonly user$: Observable<User | null> = this.session$.pipe(map(s => s?.user ?? null));

  get user(): User | null { return this.session$.value?.user ?? null; }
  get token(): string | null { return this.session$.value?.token ?? null; }
  get isStaff(): boolean { return !!this.user && this.user.role !== 'CLAIMANT'; }

  hasRole(...roles: Role[]): boolean { return !!this.user && roles.includes(this.user.role); }

  login(username: string, password: string): Observable<User> {
    return this.http.post<LoginResponse>('/api/auth/login', { username, password }).pipe(
      tap(res => this.store({ token: res.accessToken, expiresAt: res.expiresAt, user: res.user })),
      map(res => res.user));
  }

  logout(): void {
    try { sessionStorage.removeItem(STORAGE_KEY); } catch { /* storage unavailable */ }
    this.session$.next(null);
    this.router.navigateByUrl('/login');
  }

  homeUrl(): string { return this.isStaff ? '/staff' : '/claimant'; }

  private store(s: Session) {
    try { sessionStorage.setItem(STORAGE_KEY, JSON.stringify(s)); } catch { /* storage unavailable */ }
    this.session$.next(s);
  }

  private restore(): Session | null {
    try {
      const raw = sessionStorage.getItem(STORAGE_KEY);
      if (!raw) return null;
      const s = JSON.parse(raw) as Session;
      return new Date(s.expiresAt).getTime() > Date.now() ? s : null;
    } catch { return null; }
  }
}
