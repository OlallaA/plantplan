package com.olalla.plantplan.security;

import com.olalla.plantplan.repository.RevokedSessionRepository;
import com.olalla.plantplan.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RevokedSessionRepository revokedSessions;

    public JwtAuthFilter(JwtService jwtService, UserRepository userRepository, RevokedSessionRepository revokedSessions) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.revokedSessions = revokedSessions;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length());

            jwtService.readSession(token).ifPresent(this::authenticate);
        }

        filterChain.doFilter(request, response);
    }

    private void authenticate(JwtService.SessionClaims session) {
        userRepository.findById(session.userId())
                .filter(user -> user.getCredentialVersion() == session.credentialVersion())
                .filter(user -> !revokedSessions.existsById(session.fingerprint()))
                .map(user -> new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole(), session))
                .map(principal -> new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                ))
                .ifPresent(authentication ->
                        SecurityContextHolder.getContext().setAuthentication(authentication)
                );
    }

}
