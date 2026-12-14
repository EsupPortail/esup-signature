package org.esupportail.esupsignature.service.utils.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class MDCFilter extends OncePerRequestFilter {

    public static final String MANAGED_ATTRIBUTE = MDCFilter.class.getName() + ".managed";
    public static final String USER_ID_ATTRIBUTE = MDCFilter.class.getName() + ".userId";

    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String previousUserId = MDC.get("userId");
        MDC.remove("userId");
        try {
            if(SecurityContextHolder.getContext().getAuthentication() != null) {
                String name = SecurityContextHolder.getContext().getAuthentication().getName();
                request.setAttribute(USER_ID_ATTRIBUTE, name);
            }
            Object userId = request.getAttribute(USER_ID_ATTRIBUTE);
            if (userId instanceof String name) {
                MDC.put("userId", name);
            }
            if(response.isCommitted()) return;
            filterChain.doFilter(request, response);
        } finally {
            if (!Boolean.TRUE.equals(request.getAttribute(MANAGED_ATTRIBUTE))) {
                MDC.remove("userId");
                if (previousUserId != null) {
                    MDC.put("userId", previousUserId);
                }
            }
        }
    }
}
