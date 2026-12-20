package com.gigfinder.config;

import com.gigfinder.security.JwtAuthenticationFilter;
import com.gigfinder.service.UserDetailsServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableMethodSecurity(jsr250Enabled = true)
public class SecurityConfig {

    @Autowired
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @Autowired
    private UserDetailsServiceImpl userDetailsService;

    @Value("${app.cors.allowed-origins}")
    private List<String> allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
          .csrf(csrf -> csrf.disable())
          .cors(cors -> {})
          .headers(headers -> headers
              // SAMEORIGIN rather than off: the dev-only H2 console needs frames, nothing else does.
              .frameOptions(frame -> frame.sameOrigin())
              // The API only returns data (JSON, uploaded files), so its responses may load or
              // run nothing and can't be framed. Not for the H2 console or the SockJS endpoint,
              // which are HTML pages. The web apps get their own policy (see their vite.config.ts
              // and nginx.conf).
              .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                  request -> {
                      String path = request.getRequestURI().substring(request.getContextPath().length());
                      return !path.startsWith("/h2-console") && !path.startsWith("/ws");
                  },
                  new StaticHeadersWriter("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'")))
              .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
          .userDetailsService(userDetailsService) // ➤ this tells Spring to use your UserDetailsService
          .authorizeHttpRequests(auth -> auth
              // Public endpoints
              .requestMatchers("/").permitAll()
              .requestMatchers("/h2-console/**").permitAll()
              // WebSocket handshake: authentication happens on the STOMP CONNECT frame instead
              // (WebSocketAuthInterceptor), since browsers can't add headers to the handshake.
              .requestMatchers("/ws/**").permitAll()
              .requestMatchers("/api/auth/**","/api/categories/**").permitAll()
              // The Contact page works without signing in (rate-limited per address)
              .requestMatchers(HttpMethod.POST, "/api/contact").permitAll()
              // Spring uses the first matching rule, so these must come before the
              // permitAll for GET /api/jobs/** below.
              .requestMatchers(HttpMethod.GET, "/api/jobs/me").authenticated()
              .requestMatchers(HttpMethod.GET, "/api/jobs/search").authenticated()
              .requestMatchers(HttpMethod.GET, "/api/jobs/ratings").authenticated()
              .requestMatchers(HttpMethod.GET, "/api/jobs/worker/nearby").authenticated()
              .requestMatchers(HttpMethod.GET, "/api/jobs/*/completion-code").authenticated()
              .requestMatchers(HttpMethod.GET, "/api/jobs/**").permitAll()
              .requestMatchers(HttpMethod.GET, "/api/jobs").permitAll()
              .requestMatchers(HttpMethod.POST, "/api/jobs").authenticated()
              .requestMatchers(HttpMethod.PUT, "/api/jobs/*/accept").authenticated()
              .requestMatchers(HttpMethod.PUT, "/api/jobs/*/start").authenticated()
              .requestMatchers(HttpMethod.PUT, "/api/jobs/*/complete").authenticated()
                                        .requestMatchers(HttpMethod.POST, "/api/jobs/*/rating").authenticated()
                          .requestMatchers(HttpMethod.POST, "/api/jobs/reports").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/notifications/**").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/notifications/**").authenticated()
                          .requestMatchers(HttpMethod.POST, "/api/payments").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/payments/**").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/payments/**").authenticated()
                          // Scheduling endpoints
                          .requestMatchers(HttpMethod.POST, "/api/scheduling/**").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/scheduling/**").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/scheduling/**").authenticated()
                          // Messaging endpoints
                          .requestMatchers(HttpMethod.POST, "/api/messages").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/messages/**").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/messages/**").authenticated()
                          // Address management endpoints
                          .requestMatchers(HttpMethod.POST, "/api/addresses").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/addresses/**").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/addresses/**").authenticated()
                          .requestMatchers(HttpMethod.DELETE, "/api/addresses/**").authenticated()
                          // Service package endpoints
                          // The package catalogue is read by everyone signed in, managed by admins.
                          .requestMatchers(HttpMethod.POST, "/api/service-packages").hasRole("ADMIN")
                          .requestMatchers(HttpMethod.PUT, "/api/service-packages/**").hasRole("ADMIN")
                          .requestMatchers(HttpMethod.DELETE, "/api/service-packages/**").hasRole("ADMIN")
                          .requestMatchers(HttpMethod.GET, "/api/service-packages/**").authenticated()
                          // Worker endpoints
                          .requestMatchers(HttpMethod.GET, "/api/workers").permitAll()
                          .requestMatchers(HttpMethod.GET, "/api/workers/{id:\\d+}").permitAll()
                          .requestMatchers(HttpMethod.GET, "/api/workers/me").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/workers/verification").authenticated()
                          .requestMatchers(HttpMethod.PUT, "/api/workers/availability").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/workers/available").permitAll()
                          // Wallet endpoints
                          .requestMatchers(HttpMethod.GET, "/api/wallet/balance").authenticated()
                          .requestMatchers(HttpMethod.POST, "/api/wallet/add-money").authenticated()
                          .requestMatchers(HttpMethod.POST, "/api/wallet/withdraw").authenticated()
                          .requestMatchers(HttpMethod.GET, "/api/wallet/transactions").authenticated()
                          // Admin endpoints (restricted to admin users)
                          .requestMatchers("/api/admin/**").hasRole("ADMIN")
                          // Monitoring: the up/down check is public, everything else is for admins
                          .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                          .requestMatchers("/actuator/**").hasRole("ADMIN")
                          .anyRequest().authenticated()
          )
          .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("*"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
