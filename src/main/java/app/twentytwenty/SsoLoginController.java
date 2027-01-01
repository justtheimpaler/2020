package app.twentytwenty;

import java.io.IOException;
import java.security.Principal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@RestController
public class SsoLoginController {
  private static final Logger log = LoggerFactory.getLogger(SsoLoginController.class);

  private final JdbcTemplate jdbc;
  private final AdministrationAccess access;
  private final HttpSessionSecurityContextRepository repository;

  private record Target(long profileId, long accountUserId, String username, String passwordHash, long securityVersion) {
  }

  public SsoLoginController(JdbcTemplate jdbc, HttpSessionSecurityContextRepository repository) {
    this.jdbc = jdbc;
    this.access = new AdministrationAccess(jdbc);
    this.repository = repository;
  }

  @GetMapping("/ssologin")
  public void login(@RequestParam String username, Principal actor, HttpServletRequest request,
      HttpServletResponse response) throws IOException {
    log.info("*** SSO 1 - Login attempt for user {}", username);
//    access.requireAdmin(actor);

    // --- VERIFY SAML TOKEN HERE ---

    // --- VERIFY SAML TOKEN HERE ---

    log.info("*** SSO 2");
    var values = jdbc.queryForList("select value from property where name = ?", String.class, "SSO_ENABLED");
    boolean ssoEnabled = !values.isEmpty() && values.getFirst() != null
        && "true".equalsIgnoreCase(values.getFirst().trim());
    log.info("*** SSO 2.5 - ssoEnabled = {}", ssoEnabled);
    if (!ssoEnabled)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    log.info("*** SSO 3");

    var targets = jdbc.query("""
        select p.id as profile_id, u.id as account_user_id, u.username, u.password_hash, p.security_version
        from "user" u join profile p on p.user_id = u.id and p.enabled
        where u.username = ? order by p.team_id nulls first, p.id limit 1
        """, (rs, row) -> new Target(rs.getLong("profile_id"), rs.getLong("account_user_id"),
        rs.getString("username"), rs.getString("password_hash"), rs.getLong("security_version")), username);
    if (targets.isEmpty())
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Enabled user not found");
    log.info("*** SSO 4");

    var target = targets.getFirst();
    var roles = new java.util.ArrayList<String>();
    roles.add("USER");
    roles.addAll(jdbc.queryForList("""
        select distinct r.role_type from "grant" g join role r on r.id = g.role_id left join team t on t.id = r.team_id
        where g.user_id in (select id from profile where user_id = ? and enabled) and g.revoked_at is null and r.enabled
          and (r.role_type = 'ADMIN' and r.team_id is null or t.enabled)
        """, String.class, target.accountUserId()));
    var details = User.withUsername(target.username()).password(target.passwordHash()).roles(roles.toArray(String[]::new)).build();
    var principal = new SecurityConfiguration.AccountUser(details, target.profileId(), target.accountUserId(), target.securityVersion());
    var authenticated = org.springframework.security.authentication.UsernamePasswordAuthenticationToken
        .authenticated(principal, null, principal.getAuthorities());

    log.info("*** SSO 5");
    if (request.getSession(false) != null)
      request.changeSessionId();
    else
      request.getSession(true);
    log.info("*** SSO 6");
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authenticated);
    SecurityContextHolder.setContext(context);
    repository.saveContext(context, request, response);
    CookieCsrfTokenRepository.withHttpOnlyFalse().saveToken(null, request, response);

//    log.warn("Administrator {} started impersonation as {}", actor.getName(), target.username());
    response.sendRedirect("/");
  }
}