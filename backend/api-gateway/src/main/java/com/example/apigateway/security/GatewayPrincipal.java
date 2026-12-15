package com.example.apigateway.security;

import java.security.Principal;

public record GatewayPrincipal(String userId, String role, String companyId, String email) implements Principal {
    public GatewayPrincipal(String userId, String role) {
        this(userId, role, null, null);
    }

    public GatewayPrincipal(String userId, String role, String companyId) {
        this(userId, role, companyId, null);
    }

    @Override
    public String getName() {
        return userId;
    }
}

