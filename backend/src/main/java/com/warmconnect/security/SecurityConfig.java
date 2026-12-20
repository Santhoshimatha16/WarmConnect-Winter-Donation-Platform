package com.warmconnect.security;

import com.warmconnect.model.UserRole;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/auth/register", "/api/auth/login").permitAll()
                        .requestMatchers("/api/auth/me").authenticated()
                        .requestMatchers("/api/admin/**").hasRole(UserRole.ADMIN.name())
                        .requestMatchers("/api/beneficiary/**")
                        .hasRole(UserRole.BENEFICIARY.name())
                        .requestMatchers("/api/donors/**")
                        .hasRole(UserRole.DONOR.name())
                        .requestMatchers("/api/volunteers/**")
                        .hasRole(UserRole.VOLUNTEER.name())
                        .requestMatchers("/api/notifications", "/api/notifications/**")
                        .hasAnyRole(
                                UserRole.DONOR.name(),
                                UserRole.VOLUNTEER.name(),
                                UserRole.BENEFICIARY.name(),
                                UserRole.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/api/donations")
                        .hasRole(UserRole.DONOR.name())
                        .requestMatchers(HttpMethod.GET, "/api/donations/mine")
                        .hasRole(UserRole.DONOR.name())
                        .requestMatchers(HttpMethod.GET, "/api/donations")
                        .hasRole(UserRole.ADMIN.name())
                        .requestMatchers(HttpMethod.GET, "/api/donations/*")
                        .hasAnyRole(UserRole.DONOR.name(), UserRole.ADMIN.name())
                        .requestMatchers(HttpMethod.PUT, "/api/donations/*")
                        .hasAnyRole(UserRole.DONOR.name(), UserRole.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/api/donations/*/cancel")
                        .hasRole(UserRole.DONOR.name())
                        .requestMatchers(HttpMethod.PATCH, "/api/donations/*/status")
                        .hasRole(UserRole.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/api/donations/*/image")
                        .hasAnyRole(UserRole.DONOR.name(), UserRole.ADMIN.name())
                        .requestMatchers(HttpMethod.GET, "/api/donations/*/image")
                        .hasAnyRole(
                                UserRole.DONOR.name(),
                                UserRole.ADMIN.name(),
                                UserRole.VOLUNTEER.name())
                        .requestMatchers("/api/donations", "/api/donations/**").denyAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/api/**").denyAll()
                        .anyRequest().denyAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    private Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter() {
        return jwt -> {
            String role = jwt.getClaimAsString("role");
            List<SimpleGrantedAuthority> authorities = role != null
                    && isKnownRole(role)
                    ? List.of(new SimpleGrantedAuthority("ROLE_" + role))
                    : List.of();
            return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
        };
    }

    private boolean isKnownRole(String role) {
        try {
            UserRole.valueOf(role);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
