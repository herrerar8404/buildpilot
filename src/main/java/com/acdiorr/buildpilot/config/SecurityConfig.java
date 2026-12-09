package com.acdiorr.buildpilot.config;

import com.acdiorr.buildpilot.access.Collaboration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    HttpSessionSecurityContextRepository sessionContexts() { return new HttpSessionSecurityContextRepository(); }

    @Bean
    ApplicationRunner ownerBootstrap(Collaboration collaboration,
                                    @Value("${buildpilot.collaboration.owner:}") String username,
                                    @Value("${buildpilot.collaboration.owner-password:}") String password) {
        return args -> collaboration.provisionOwner(username, password);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Collaboration collaboration,
                                            HttpSessionSecurityContextRepository sessions) throws Exception {
        http.requestCache(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .securityContext(context -> context.securityContextRepository(sessions));
        if (collaboration.enabled()) {
            http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/v1/session", "/api/v1/session/login").permitAll()
                .requestMatchers("/api/v1/**", "/swagger-ui.html", "/swagger-ui/**", "/api-docs/**").authenticated()
                .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, error) -> response.setStatus(401)));
        } else {
            http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/api/v1/**", "/swagger-ui.html", "/swagger-ui/**", "/api-docs/**", "/api-docs.yaml").permitAll()
                    .anyRequest().denyAll());
        }
        return http.build();
    }
}
