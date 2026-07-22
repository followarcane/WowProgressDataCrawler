package followarcane.wowdatacrawler.infrastructure.persistence;

import followarcane.wowdatacrawler.domain.model.User;
import followarcane.wowdatacrawler.infrastructure.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
public class DatabaseSeeder implements CommandLineRunner {

    private final UserRepository userRepository;

    @Value("${wdc.basic.username:}")
    private String basicUsername;

    @Value("${wdc.basic.password:}")
    private String basicPassword;

    @Override
    public void run(String... strings) {
        if (userRepository.count() > 0) {
            return;
        }

        if (!StringUtils.hasText(basicUsername) || !StringUtils.hasText(basicPassword)) {
            log.warn("No users in DB and WDC_BASIC_USER/WDC_BASIC_PASSWORD not set — API Basic auth will have no credentials until a user is created.");
            return;
        }

        User user = new User();
        user.setUsername(basicUsername);
        user.setPassword(PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(basicPassword));
        user.setRole("ROLE_ADMIN");
        userRepository.save(user);
        log.info("Seeded Basic auth admin user from WDC_BASIC_* env");
    }
}
