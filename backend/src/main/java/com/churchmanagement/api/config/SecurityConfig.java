package com.churchmanagement.api.config;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.churchmanagement.api.security.CustomUserDetailsService;
import com.churchmanagement.api.security.JwtAuthenticationFilter;

import jakarta.servlet.DispatcherType;

@Configuration
public class SecurityConfig {

    // The single CORS policy for the API. Spring Security applies it before any controller.
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    AuthenticationProvider authenticationProvider(
            CustomUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) {

        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();

        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);

        return provider;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        AuthenticationProvider authenticationProvider,
        JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authenticationProvider(authenticationProvider)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> auth
        // Without this, every error page is replaced by a 401 and users are logged out.
        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

        .requestMatchers(
                "/api/auth/**",
                "/actuator/health"
        ).permitAll()

        .requestMatchers("/api/account", "/api/account/**").authenticated()

        .requestMatchers("/api/admin/**")
        .hasRole("ADMIN")

        .requestMatchers(HttpMethod.POST,
                "/api/members", "/api/events", "/api/donations",
                "/api/volunteers", "/api/communications")
        .hasAnyRole("ADMIN", "PASTOR", "SECRETARY", "TREASURER")

        .requestMatchers(HttpMethod.PUT,
                "/api/members/**", "/api/events/**", "/api/donations/**",
                "/api/volunteers/**", "/api/communications/**")
        .hasAnyRole("ADMIN", "PASTOR", "SECRETARY", "TREASURER")

        .requestMatchers(HttpMethod.DELETE,
                "/api/members/**", "/api/events/**", "/api/donations/**",
                "/api/volunteers/**", "/api/communications/**")
        .hasAnyRole("ADMIN", "PASTOR", "SECRETARY", "TREASURER")

        // Giving, pastoral care and reports are private: members cannot read them.
        .requestMatchers(HttpMethod.GET,
                "/api/donations/**", "/api/funds/**", "/api/care/**", "/api/reports/**")
        .hasAnyRole("ADMIN", "PASTOR", "SECRETARY", "TREASURER")

        .requestMatchers(HttpMethod.GET, "/api/**")
        .hasAnyRole("ADMIN", "PASTOR", "SECRETARY", "TREASURER", "MEMBER")

        .anyRequest().denyAll()
);
http.addFilterBefore(
        jwtAuthenticationFilter,
        UsernamePasswordAuthenticationFilter.class
);

        return http.build();
    }
}
