package com.chubb.claims.common;

/** Caller is authenticated and may see the resource but lacks authority for this action. Maps to 403. */
public class ForbiddenActionException extends RuntimeException {
    public ForbiddenActionException(String message) { super(message); }
}
