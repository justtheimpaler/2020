package app.twentytwenty;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {
    static final class AccountUser extends User {
        private static final long serialVersionUID = 1L;
        final long id;
        final long accountUserId;
        final long securityVersion;

        AccountUser(UserDetails user, long id, long securityVersion) {
            this(user, id, id, securityVersion);
        }

        AccountUser(UserDetails user, long id, long accountUserId, long securityVersion) {
            super(user.getUsername(), user.getPassword(), user.isEnabled(), user.isAccountNonExpired(),
                    user.isCredentialsNonExpired(), user.isAccountNonLocked(), user.getAuthorities());
            this.id = id;
            this.accountUserId = accountUserId;
            this.securityVersion = securityVersion;
        }
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    UserDetailsService users(JdbcTemplate jdbc) {
        return username -> {
            var users = jdbc.query("""
                    select u.id as profile_id, a.id as account_user_id, a.username, a.password_hash,
                      u.enabled, u.security_version,
                      exists(select 1 from profile p join "grant" g on g.user_id = p.id join role r on r.id = g.role_id
                        where p.user_id = a.id and p.enabled
                        and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null) as is_admin,
                      exists(select 1 from profile p join "grant" g on g.user_id = p.id
                        join role r on r.id = g.role_id join team t on t.id = r.team_id
                        where p.user_id = a.id and p.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled
                          and g.revoked_at is null and t.enabled) as is_maintainer,
                      exists(select 1 from profile p join "grant" g on g.user_id = p.id
                        join role r on r.id = g.role_id join team t on t.id = r.team_id
                        where p.user_id = a.id and p.enabled and r.role_type = 'QUERY USER' and r.enabled
                          and g.revoked_at is null and t.enabled) as is_query_user
                    from "user" a join profile u on u.user_id = a.id and u.enabled
                    where a.username = ? order by u.team_id nulls first, u.id limit 1
                    """, (rs, row) -> {
                var roles = new ArrayList<String>();
                roles.add("USER");
                if (rs.getBoolean("is_admin")) roles.add("ADMIN");
                if (rs.getBoolean("is_maintainer")) roles.add("MAINTAINER");
                if (rs.getBoolean("is_query_user")) roles.add("QUERY USER");
                return new AccountUser(User.withUsername(rs.getString("username")).password(rs.getString("password_hash"))
                        .roles(roles.toArray(String[]::new)).disabled(!rs.getBoolean("enabled")).build(),
                        rs.getLong("profile_id"), rs.getLong("account_user_id"), rs.getLong("security_version"));
            }, username);
            if (users.isEmpty()) throw new UsernameNotFoundException("Invalid credentials");
            return users.getFirst();
        };
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, HttpSessionSecurityContextRepository repository, JdbcTemplate jdbc) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/csrf", "/api/auth/login", "/api/config/badge", "/api/config/version", "/error").permitAll()
                        .requestMatchers("/api/admin/**").hasAnyRole("ADMIN", "MAINTAINER")
                        .requestMatchers("/api/queries", "/api/queries/**").hasAnyRole("ADMIN", "MAINTAINER", "QUERY USER")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .securityContext(context -> context.securityContextRepository(repository))
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                            throws ServletException, IOException {
                        var authentication = SecurityContextHolder.getContext().getAuthentication();
                        if (authentication != null && authentication.getPrincipal() instanceof AccountUser account
                                && !Boolean.TRUE.equals(jdbc.queryForObject("""
                                select exists(select 1 from profile where id = ? and user_id = ? and username = ?
                                  and enabled and security_version = ?)
                                """, Boolean.class, account.id, account.accountUserId, account.getUsername(), account.securityVersion))) {
                            SecurityContextHolder.clearContext();
                            if (request.getSession(false) != null) request.getSession(false).invalidate();
                            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
                            return;
                        }
                        chain.doFilter(request, response);
                    }
                }, AuthorizationFilter.class)
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, ex) -> response.sendError(HttpServletResponse.SC_UNAUTHORIZED))
                        .accessDeniedHandler((request, response, ex) -> response.sendError(HttpServletResponse.SC_FORBIDDEN)))
                .logout(logout -> logout.logoutUrl("/api/auth/logout").deleteCookies("JSESSIONID", "XSRF-TOKEN")
                        .logoutSuccessHandler((request, response, auth) -> response.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                .build();
    }
}