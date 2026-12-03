package com.example.recruitment_service.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.UUID;

import org.springframework.security.test.context.support.WithSecurityContext;

@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = WithMockUserPrincipal.MockUserPrincipalSecurityContextFactory.class)
public @interface WithMockUserPrincipal {
    String userId() default "";
    String role() default "CANDIDATE";
    String companyId() default "";
    String email() default "test@example.com";

    class MockUserPrincipalSecurityContextFactory implements org.springframework.security.test.context.support.WithSecurityContextFactory<WithMockUserPrincipal> {
        @Override
        public org.springframework.security.core.context.SecurityContext createSecurityContext(WithMockUserPrincipal annotation) {
            String userIdStr = annotation.userId().isEmpty() ? UUID.randomUUID().toString() : annotation.userId();
            String companyIdStr = annotation.companyId().isEmpty() ? null : annotation.companyId();

            UserPrincipal principal = new UserPrincipal(
                    UUID.fromString(userIdStr),
                    annotation.role(),
                    companyIdStr == null || companyIdStr.isBlank() ? null : UUID.fromString(companyIdStr),
                    annotation.email());

            String authority = annotation.role().startsWith("ROLE_") ? annotation.role() : "ROLE_" + annotation.role();
            var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                    principal, null, java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(authority)));

            var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            return context;
        }
    }
}