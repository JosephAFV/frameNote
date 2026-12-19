package com.framenote.common.security;

/**
 * Encabezados de identidad inyectados exclusivamente por el API Gateway tras validar el JWT.
 * Ningún microservicio interno procesa tokens JWT directamente.
 */
public final class GatewayHeaders {
    public static final String ACCOUNT_ID = "X-Account-Id";
    public static final String ACCOUNT_EMAIL = "X-Account-Email";
    public static final String ACCOUNT_NAME = "X-Account-Name";

    private GatewayHeaders() {}
}
