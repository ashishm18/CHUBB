package com.chubb.claims.claim.app;

/** Commands a user can issue against a claim. The API tells the UI which ones are currently allowed. */
public enum ClaimAction {
    ASSIGN_TO_ME, REASSIGN, REQUEST_INFO, PROVIDE_INFO, ADD_NOTE, UPDATE_RESERVE, APPROVE, REJECT, SETTLE, WITHDRAW
}
