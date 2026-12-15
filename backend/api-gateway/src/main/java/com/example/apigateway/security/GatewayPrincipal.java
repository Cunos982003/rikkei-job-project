package com.example.apigateway.security;

import java.security.Principal;

public record GatewayPrincipal(String userId, String role, String companyId) implements Principal {
    public GatewayPrincipal(String userId, String role) {
        this(userId, role, null);
    }

    @Override
    public String getName() {
        return userId;
    }
}

