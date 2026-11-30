package com.example.expensely_backend.config;

import com.example.expensely_backend.utils.ApiRequestLoggingFilter;
import com.example.expensely_backend.utils.CustomAuthEntryPoint;
import com.example.expensely_backend.utils.JwtAuthFilter;
import lombok.Data;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Data
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	private final JwtAuthFilter jwtAuthFilter;
	private final CustomAuthEntryPoint customAuthEntryPoint;
	private final ApiRequestLoggingFilter apiRequestLoggingFilter;
	String allowedOrigins = System.getenv("ALLOWED_ORIGINS");
	String[] origins = allowedOrigins != null ? allowedOrigins.split(",") : new String[]{};

	public SecurityConfig(JwtAuthFilter jwtAuthFilter, CustomAuthEntryPoint customAuthEntryPoint,
	                      ApiRequestLoggingFilter apiRequestLoggingFilter) {
		this.jwtAuthFilter = jwtAuthFilter;
		this.customAuthEntryPoint = customAuthEntryPoint;
		this.apiRequestLoggingFilter = apiRequestLoggingFilter;
	}

	@Bean
	public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {


		http
				.cors().and()
				.csrf(AbstractHttpConfigurer::disable)
				.exceptionHandling()
				.authenticationEntryPoint(customAuthEntryPoint)
				.and()
				.authorizeHttpRequests(
						auth -> auth
								.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
								.requestMatchers("/api/mobile/auth/login", "/api/mobile/auth/refresh", "/api/mobile/auth/oauth/prepare", "/api/mobile/auth/oauth/exchange",
										"/api/users/register", "/api/users/login", "/api/users/logout",
										"/ping", "/api/users/verify-oauth-login", "/api/users" +
												"/refresh", "/api/users/verify-otp", "/api/users/resend-otp",
										"/api/users/request-password-reset", "/api/users/confirm-password-reset",
										"/users/check-auth",
										"/ws/**").permitAll() // Allow
								// public
							.anyRequest().authenticated()
				)
				.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
				.addFilterAfter(apiRequestLoggingFilter, JwtAuthFilter.class);
		return http.build();
	}

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public WebMvcConfigurer corsConfigurer() {

		return new WebMvcConfigurer() {
			@Override
			public void addCorsMappings(CorsRegistry registry) {
				registry.addMapping("/**")
						.allowedOrigins(origins)
						.allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH")
						.allowedHeaders("Content-Type", "Authorization", "X-Requested-With")
						.exposedHeaders("Set-Cookie")
						.allowCredentials(true);

				registry.addMapping("/ws/**")
						.allowedOrigins(origins)
						.allowCredentials(true);

			}
		};
	}
}
