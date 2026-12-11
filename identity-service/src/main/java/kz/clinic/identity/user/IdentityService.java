package kz.clinic.identity.user;
import kz.clinic.common.error.*;
import kz.clinic.identity.security.JwtService;
import kz.clinic.identity.user.UserDtos.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class IdentityService {
    private final UserRepository users;
    private final LoginRecordRepository logins;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final IdentityMetrics metrics;
    public IdentityService(UserRepository users, LoginRecordRepository logins, PasswordEncoder passwords, JwtService jwt, IdentityMetrics metrics) {
        this.users=users; this.logins=logins; this.passwords=passwords; this.jwt=jwt; this.metrics=metrics;
    }
    @Transactional public AuthResponse registerPatient(RegisterRequest r) { return register(r.email(),r.password(),r.firstName(),r.lastName(),r.phone(),UserRole.PATIENT,null); }
    @Transactional public AuthResponse registerDoctor(DoctorRegisterRequest r) { return register(r.email(),r.password(),r.firstName(),r.lastName(),r.phone(),UserRole.DOCTOR,r.specialization()); }
    private AuthResponse register(String email,String password,String first,String last,String phone,UserRole role,String specialization) {
        String normalized=email.trim().toLowerCase(Locale.ROOT);
        if(password.getBytes(StandardCharsets.UTF_8).length>72) throw new BadRequestException("PASSWORD_TOO_LONG", "BCrypt passwords must not exceed 72 UTF-8 bytes");
        if(users.existsByEmailIgnoreCase(normalized)) throw duplicate();
        try {
            UserAccount user=users.saveAndFlush(new UserAccount(normalized,passwords.encode(password),first.trim(),last.trim(),phone,role,specialization));
            return auth(user);
        } catch(DataIntegrityViolationException ex) { throw duplicate(); }
    }
    private ConflictException duplicate() { return new ConflictException("EMAIL_ALREADY_REGISTERED","An account with this email already exists"); }
    @Transactional public AuthResponse login(LoginRequest r) {
        UserAccount user=users.findByEmailIgnoreCase(r.email().trim()).orElseThrow(this::invalidCredentials);
        if(!user.isActive() || r.password().getBytes(StandardCharsets.UTF_8).length>72 || !passwords.matches(r.password(),user.getPasswordHash())) throw invalidCredentials();
        logins.save(user.recordLogin());
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCommit(){metrics.login();}
            });
        }
        return auth(user);
    }
    private UnauthorizedException invalidCredentials(){return new UnauthorizedException("INVALID_CREDENTIALS","Email or password is incorrect");}
    private UserAccount requireUser(Long id){return users.findById(id).orElseThrow(()->new NotFoundException("USER_NOT_FOUND","User "+id+" not found"));}
    @Transactional(readOnly=true) public UserResponse getUser(Long id){return UserResponse.from(requireUser(id));}
    @Transactional(readOnly=true) public UserResponse getDoctor(Long id){return getActive(id,UserRole.DOCTOR);}
    @Transactional(readOnly=true) public UserResponse getPatient(Long id){return getActive(id,UserRole.PATIENT);}
    private UserResponse getActive(Long id, UserRole role){return UserResponse.from(users.findByIdAndRoleAndActiveTrue(id,role).orElseThrow(()->new NotFoundException(role.name()+"_NOT_FOUND",role.name()+" "+id+" not found")));}
    @Transactional(readOnly=true) public PageResponse<UserResponse> search(UserRole role, Boolean active, String q, int page, int size) {
        Specification<UserAccount> spec=(root,query,cb)->cb.conjunction();
        if(role!=null) spec=spec.and((root,query,cb)->cb.equal(root.get("role"),role));
        if(active!=null) spec=spec.and((root,query,cb)->cb.equal(root.get("active"),active));
        if(q!=null && !q.isBlank()) {
            String term="%"+q.trim().toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%";
            spec=spec.and((root,query,cb)->cb.or(cb.like(cb.lower(root.get("email")),term,'!'),cb.like(cb.lower(root.get("firstName")),term,'!'),cb.like(cb.lower(root.get("lastName")),term,'!')));
        }
        return PageResponse.from(users.findAll(spec,PageRequest.of(page,size,Sort.by("id"))).map(UserResponse::from));
    }
    @Transactional(readOnly=true) public PageResponse<LoginResponse> history(Long id,int page,int size) {
        requireUser(id);
        return PageResponse.from(logins.findByUserId(id,PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"loggedInAt","id"))).map(LoginResponse::from));
    }
    private AuthResponse auth(UserAccount user){return new AuthResponse(jwt.issue(user),"Bearer",jwt.expiresInSeconds(),UserResponse.from(user));}
}
