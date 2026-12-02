// Mirrors the backend contract (ClaimDtos.java / OpenAPI at /v3/api-docs).
// Next step: generate these from the OpenAPI spec (openapi-generator) instead of hand-writing them.

export type Role = 'CLAIMANT' | 'HANDLER' | 'MANAGER';
export type ClaimStatus = 'SUBMITTED' | 'UNDER_REVIEW' | 'AWAITING_INFO' | 'APPROVED' | 'REJECTED' | 'SETTLED' | 'WITHDRAWN';
export type ProductType = 'MOTOR' | 'PROPERTY';
export type ClaimAction = 'ASSIGN_TO_ME' | 'REASSIGN' | 'REQUEST_INFO' | 'PROVIDE_INFO' | 'ADD_NOTE'
  | 'UPDATE_RESERVE' | 'APPROVE' | 'REJECT' | 'SETTLE' | 'WITHDRAW';

export interface User { id: string; username: string; displayName: string; role: Role; team?: string; }
export interface LoginResponse { accessToken: string; expiresAt: string; user: User; }

export interface Policy {
  id: string; policyNumber: string; productType: ProductType; market: string; currency: string;
  insuredItem: string; coverageLimit: number; excess: number; startDate: string; endDate: string;
}

export interface ClaimSummary {
  id: string; claimNumber: string; status: ClaimStatus; productType: ProductType; market: string; currency: string;
  incidentDate: string; submittedAt: string; slaDueAt: string; overdue: boolean;
  estimatedLoss: number; reserveAmount: number | null; approvedAmount: number | null;
  assignedHandlerId: string | null; assignedHandlerName: string | null; claimantName: string; updatedAt: string;
}

export interface Activity { id: string; type: string; actorName: string; message: string | null; internal: boolean; createdAt: string; }

export interface ClaimDetail {
  summary: ClaimSummary; incidentLocation: string; description: string;
  decisionReason: string | null; paidAmount: number | null; paymentReference: string | null; closedAt: string | null;
  policy: { policyNumber: string; insuredItem: string; coverageLimit: number; excess: number };
  activities: Activity[]; allowedActions: ClaimAction[]; version: number;
}

export interface Page<T> { items: T[]; page: number; size: number; totalItems: number; totalPages: number; }

export interface SubmitClaimRequest {
  policyId: string; incidentDate: string; incidentLocation: string; description: string; estimatedLoss: number;
}

export interface Handler { id: string; displayName: string; role: Role; team: string; authorityLimit: number; }

export interface HandlerWorkload {
  handlerId: string; name: string; role: Role; team: string;
  open: number; underReview: number; awaitingInfo: number; approvedAwaitingPayment: number;
  overdue: number; oldestOpenDays: number | null;
  closedLast30Days: number; avgCycleDays: number | null; approvalRate: number | null;
}
export interface TeamWorkload {
  generatedAt: string; unassigned: number; unassignedOverdue: number; totalOpen: number; totalOverdue: number;
  handlers: HandlerWorkload[];
}

export interface ExposureLine {
  market: string; productType: ProductType; currency: string;
  openClaims: number; outstandingReserve: number; approvedUnpaidClaims: number; approvedUnpaid: number;
  totalOutstanding: number; paidToDate: number;
}
export interface ExposureSummary {
  asOf: string | null; pendingEvents: number; claimsByStatus: Record<ClaimStatus, number>; lines: ExposureLine[];
}

export interface NotificationItem { id: string; claimId: string; claimNumber: string; message: string; read: boolean; createdAt: string; }
export interface NotificationFeed { unreadCount: number; items: NotificationItem[]; }

/** RFC 7807 ProblemDetail as returned by ApiExceptionHandler. */
export interface Problem { title?: string; detail?: string; status?: number; code?: string; errors?: Record<string, string>; }
