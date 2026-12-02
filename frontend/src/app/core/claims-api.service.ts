import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  ClaimDetail, ClaimSummary, ExposureSummary, Handler, Page, Policy, Problem, SubmitClaimRequest, TeamWorkload
} from './models';

/** Thin typed wrapper over the REST API. Components never build URLs themselves. */
@Injectable({ providedIn: 'root' })
export class ClaimsApi {
  private http = inject(HttpClient);

  myPolicies(): Observable<Policy[]> { return this.http.get<Policy[]>('/api/policies/mine'); }
  myClaims(): Observable<ClaimSummary[]> { return this.http.get<ClaimSummary[]>('/api/claims/mine'); }
  submit(req: SubmitClaimRequest): Observable<ClaimDetail> { return this.http.post<ClaimDetail>('/api/claims', req); }
  get(id: string): Observable<ClaimDetail> { return this.http.get<ClaimDetail>(`/api/claims/${id}`); }

  provideInfo(id: string, message: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/info-response`, { message }); }
  withdraw(id: string, message: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/withdraw`, { message }); }
  assign(id: string, handlerId?: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/assign`, { handlerId: handlerId ?? null }); }
  requestInfo(id: string, message: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/info-request`, { message }); }
  addNote(id: string, message: string, internal: boolean) { return this.http.post<ClaimDetail>(`/api/claims/${id}/notes`, { message, internal }); }
  updateReserve(id: string, amount: number, reason: string) { return this.http.put<ClaimDetail>(`/api/claims/${id}/reserve`, { amount, reason }); }
  approve(id: string, amount: number, reason: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/approve`, { amount, reason }); }
  reject(id: string, message: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/reject`, { message }); }
  settle(id: string, paymentReference: string) { return this.http.post<ClaimDetail>(`/api/claims/${id}/settle`, { paymentReference }); }

  queue(page = 0, size = 20): Observable<Page<ClaimSummary>> {
    return this.http.get<Page<ClaimSummary>>('/api/staff/claims/queue', { params: { page, size } });
  }
  search(filter: Record<string, string | number | boolean | null | undefined>): Observable<Page<ClaimSummary>> {
    let params = new HttpParams();
    Object.entries(filter).forEach(([k, v]) => { if (v !== null && v !== undefined && v !== '') params = params.set(k, String(v)); });
    return this.http.get<Page<ClaimSummary>>('/api/staff/claims', { params });
  }
  handlers(): Observable<Handler[]> { return this.http.get<Handler[]>('/api/staff/handlers'); }
  workload(): Observable<TeamWorkload> { return this.http.get<TeamWorkload>('/api/staff/workload'); }
  exposure(): Observable<ExposureSummary> { return this.http.get<ExposureSummary>('/api/exposure/summary'); }
}

/** Turns any HTTP error into one human-readable line (backend sends RFC 7807 ProblemDetail). */
export function errorMessage(err: unknown): string {
  if (err instanceof HttpErrorResponse) {
    const p = err.error as Problem | null;
    if (p?.errors) return Object.entries(p.errors).map(([f, m]) => `${f}: ${m}`).join('; ');
    if (p?.detail) return p.detail;
    if (err.status === 0) return 'Cannot reach the server. Is the backend running on :8080?';
    return `${err.status} ${err.statusText}`;
  }
  return 'Unexpected error';
}
