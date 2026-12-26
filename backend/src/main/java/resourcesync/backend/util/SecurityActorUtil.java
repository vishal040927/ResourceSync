package resourcesync.backend.util;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

public final class SecurityActorUtil {

    private SecurityActorUtil() {
    }

    public record Actor(String username, String role) {
    }

    public static Actor fromJwt(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authenticated JWT subject is required.");
        }
        String role = jwt.getClaimAsString("role");
        if (role == null || role.isBlank()) {
            role = "UNKNOWN";
        }
        return new Actor(jwt.getSubject().trim(), role.trim().toUpperCase());
    }

    public static Actor currentOrFallback(String fallbackUsername, String fallbackRole) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Jwt jwt) {
            return fromJwt(jwt);
        }
        if (auth != null && auth.isAuthenticated() && auth.getName() != null
                && !auth.getName().isBlank() && !"anonymousUser".equals(auth.getName())) {
            String role = auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .map(a -> a.startsWith("ROLE_") ? a.substring(5) : a)
                    .findFirst()
                    .orElse(fallbackRole);
            return new Actor(auth.getName().trim(), role);
        }
        return new Actor(fallbackUsername, fallbackRole);
    }
}
