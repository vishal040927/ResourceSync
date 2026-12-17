
package resourcesync.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import resourcesync.backend.entity.AppUser;
import resourcesync.backend.enums.Role;
import resourcesync.backend.repository.AppUserRepository;

@Component
public class AdminBootstrap implements ApplicationRunner {

    @Value("${RESOURCESYNC_BOOTSTRAP_ADMIN_USERNAME:}")
    private String adminUsername;

    @Value("${RESOURCESYNC_BOOTSTRAP_ADMIN_PASSWORD:}")
    private String adminPassword;

    @Value("${RESOURCESYNC_BOOTSTRAP_ADMIN_FULLNAME:}")
    private String adminFullName;

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrap(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {

        if (adminUsername.isBlank()
                || adminPassword.isBlank()
                || adminFullName.isBlank()) {

            System.out.println(
                    "Admin bootstrap skipped: configuration not provided."
            );
            return;
        }

        if (adminPassword.length() < 6) {
            throw new IllegalStateException(
                    "Bootstrap administrator password must contain at least 6 characters."
            );
        }

        if (userRepository.existsByUsernameIgnoreCase(adminUsername)) {
            System.out.println(
                    "Bootstrap administrator already exists."
            );
            return;
        }

        AppUser admin = new AppUser();

        admin.setUsername(adminUsername.trim());
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setFullName(adminFullName.trim());
        admin.setRole(Role.ADMIN);
        admin.setEnabled(true);

        userRepository.save(admin);

        System.out.println(
                "Initial ResourceSync administrator created successfully."
        );
    }
}
