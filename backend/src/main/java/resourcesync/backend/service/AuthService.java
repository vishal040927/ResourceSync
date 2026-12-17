
package resourcesync.backend.service;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import resourcesync.backend.dto.request.LoginRequest;
import resourcesync.backend.dto.response.LoginResponse;
import resourcesync.backend.entity.AppUser;
import resourcesync.backend.repository.AppUserRepository;

@Service
public class AuthService {

    private static final long TOKEN_EXPIRY_SECONDS = 8 * 60 * 60;

    private final AuthenticationManager authenticationManager;
    private final AppUserRepository userRepository;
    private final JwtService jwtService;

    public AuthService(
            AuthenticationManager authenticationManager,
            AppUserRepository userRepository,
            JwtService jwtService) {

        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {

        try {
            Authentication authentication =
                    authenticationManager.authenticate(
                            new UsernamePasswordAuthenticationToken(
                                    request.getUsername().trim(),
                                    request.getPassword()
                            )
                    );

            if (!authentication.isAuthenticated()) {
                throw new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Invalid username or password"
                );
            }

            AppUser appUser = userRepository
                    .findByUsernameIgnoreCase(request.getUsername().trim())
                    .orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.UNAUTHORIZED,
                                    "Invalid username or password"
                            )
                    );

            if (!appUser.isEnabled()) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "User account is disabled"
                );
            }

            String token = jwtService.generateToken(appUser);

            return new LoginResponse(
                    token,
                    appUser.getId(),
                    appUser.getUsername(),
                    appUser.getFullName(),
                    appUser.getRole().name(),
                    TOKEN_EXPIRY_SECONDS
            );

        } catch (AuthenticationException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid username or password"
            );
        }
    }
}
