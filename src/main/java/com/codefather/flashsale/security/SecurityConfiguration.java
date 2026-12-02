
package com.codefather.flashsale.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    FilterRegistrationBean<Filter> adminKeyFilter(
            @Value("${flashsale.security.admin-key:}")
            String apiKey) {

        return registration(
                "adminKeyFilter",
                apiKey,
                "/api/v1/admin/*",
                "/api/v1/ops/*",
                "/actuator/*"
        );
    }

    @Bean
    FilterRegistrationBean<Filter> paymentKeyFilter(
            @Value("${flashsale.security.payment-key:}")
            String apiKey) {

        return registration(
                "paymentKeyFilter",
                apiKey,
                "/api/v1/payments/*"
        );
    }

    private FilterRegistrationBean<Filter> registration(
            String name,
            String expectedKey,
            String... patterns) {

        Filter filter = (request, response, chain) -> {

            HttpServletRequest httpRequest =
                    (HttpServletRequest) request;

            HttpServletResponse httpResponse =
                    (HttpServletResponse) response;

            String path = httpRequest.getServletPath();

            if (name.equals("adminKeyFilter")
                    && path.equals("/actuator/health")
                    && "GET".equals(httpRequest.getMethod())) {

                chain.doFilter(request, response);
                return;
            }

            String providedKey =
                    httpRequest.getHeader("X-API-Key");

            if (expectedKey.isBlank()
                    || providedKey == null
                    || !MessageDigest.isEqual(
                            expectedKey.getBytes(
                                    StandardCharsets.UTF_8),
                            providedKey.getBytes(
                                    StandardCharsets.UTF_8))) {

                httpResponse.sendError(
                        HttpServletResponse.SC_UNAUTHORIZED,
                        "Missing or invalid API key"
                );

                return;
            }

            chain.doFilter(request, response);
        };

        FilterRegistrationBean<Filter> registration =
                new FilterRegistrationBean<>();

        registration.setFilter(filter);
        registration.setName(name);
        registration.addUrlPatterns(patterns);
        registration.setOrder(10);

        return registration;
    }
}
