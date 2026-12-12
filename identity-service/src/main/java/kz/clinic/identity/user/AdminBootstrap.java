package kz.clinic.identity.user;
import kz.clinic.identity.security.IdentityProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final IdentityProperties props; private final UserRepository users; private final PasswordEncoder passwords;
    public AdminBootstrap(IdentityProperties props,UserRepository users,PasswordEncoder passwords){this.props=props;this.users=users;this.passwords=passwords;}
    @Override @Transactional public void run(ApplicationArguments args) {
        String email=props.adminEmail(), password=props.adminPassword();
        if ((email==null || email.isBlank()) && (password==null || password.isBlank())) return;
        if(email==null || !email.contains("@") || password==null || password.length()<12 || password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("Provide ADMIN_EMAIL and ADMIN_PASSWORD (12–72 bytes)");
        String normalized=email.trim().toLowerCase(Locale.ROOT);
        var existing=users.findByEmailIgnoreCase(normalized);
        if(existing.isPresent()) {
            if(existing.get().getRole()!=UserRole.ADMIN) throw new IllegalStateException("Configured admin email belongs to a non-admin account");
            return;
        }
        users.save(new UserAccount(normalized,passwords.encode(password),"System","Administrator",null,UserRole.ADMIN,null));
    }
}
