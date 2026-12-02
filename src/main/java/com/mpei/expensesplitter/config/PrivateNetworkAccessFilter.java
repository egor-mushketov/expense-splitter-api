package com.mpei.expensesplitter.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Adds Private Network Access (PNA) opt-in header before CORS preflight short-circuiting
 * so HTTPS frontends (e.g. GitHub Pages) can call localhost.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PrivateNetworkAccessFilter extends OncePerRequestFilter {

    private static final String REQUEST_HEADER = "Access-Control-Request-Private-Network";
    private static final String ALLOW_HEADER = "Access-Control-Allow-Private-Network";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if ("true".equalsIgnoreCase(request.getHeader(REQUEST_HEADER))) {
            response.setHeader(ALLOW_HEADER, "true");
        }
        filterChain.doFilter(request, response);
    }
}
