package app.twentytwenty;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

  private final AuthenticationManager authentication;
  private final HttpSessionSecurityContextRepository repository;

  public record Login(String username, String password) {
  }

  public AuthController(AuthenticationManager authentication, HttpSessionSecurityContextRepository repository) {
    this.authentication = authentication;
    this.repository = repository;
  }

  @GetMapping("/csrf")
  public Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken());
  }

  @PostMapping("/login")
  public Map<String, Object> login(@RequestBody Login login, HttpServletRequest request, HttpServletResponse response) {
    if (login.username() == null || login.password() == null || login.username().length() > 100
        || login.password().length() > 200) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
    }
    try {
      Authentication authenticated = authentication
          .authenticate(UsernamePasswordAuthenticationToken.unauthenticated(login.username(), login.password()));
      if (request.getSession(false) != null)
        request.changeSessionId();
      var context = SecurityContextHolder.createEmptyContext();
      context.setAuthentication(authenticated);
      SecurityContextHolder.setContext(context);
      repository.saveContext(context, request, response);
      CookieCsrfTokenRepository.withHttpOnlyFalse().saveToken(null, request, response);
      return identity(authenticated);
    } catch (AuthenticationException ex) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
    }
  }

  @GetMapping("/me")
  public Map<String, Object> me(Authentication authentication) {
    return identity(authentication);
  }

  private Map<String, Object> identity(Authentication authentication) {
    return Map.of("username", authentication.getName(), "admin",
        authentication.getAuthorities().stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN")),
        "maintainer",
        authentication.getAuthorities().stream()
            .anyMatch(authority -> authority.getAuthority().equals("ROLE_MAINTAINER")
                || authority.getAuthority().equals("ROLE_ADMIN")),
        "queryUser", authentication.getAuthorities().stream()
            .anyMatch(authority -> authority.getAuthority().equals("ROLE_QUERY_USER")));
  }

}