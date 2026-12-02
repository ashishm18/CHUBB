package com.chubb.claims.common;

/** Request is well-formed but violates a domain rule (e.g. illegal status transition). Maps to 422. */
public class BusinessRuleException extends RuntimeException {
    private final String code;
    public BusinessRuleException(String code, String message) { super(message); this.code = code; }
    public String getCode() { return code; }
}
