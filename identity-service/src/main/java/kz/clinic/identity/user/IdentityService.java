package kz.clinic.identity.user;

import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.UnauthorizedException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.identity.security.JwtService;
import kz.clinic.identity.user.UserDtos.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityService {
    private final UserRepository users; private final PasswordEncoder passwords; private final JwtService jwt;
    public IdentityService(UserRepository users, PasswordEncoder passwords, JwtService jwt){this.users=users;this.passwords=passwords;this.jwt=jwt;}
    @Transactional public AuthResponse registerPatient(RegisterRequest req){return register(req.email(),req.password(),req.firstName(),req.lastName(),req.phone(),UserRole.PATIENT,null);}
    @Transactional public AuthResponse registerDoctor(DoctorRegisterRequest req){return register(req.email(),req.password(),req.firstName(),req.lastName(),req.phone(),UserRole.DOCTOR,req.specialization());}
    private AuthResponse register(String email,String password,String first,String last,String phone,UserRole role,String specialization){
        String normalized=email.trim().toLowerCase();
        if(users.existsByEmailIgnoreCase(normalized)) throw new ConflictException("EMAIL_ALREADY_REGISTERED","An account with this email already exists");
        UserAccount user=users.save(new UserAccount(normalized,passwords.encode(password),first.trim(),last.trim(),phone,role,specialization));
        return auth(user);
    }
    @Transactional(readOnly=true) public AuthResponse login(LoginRequest req){
        UserAccount user=users.findByEmailIgnoreCase(req.email().trim()).orElseThrow(()->new UnauthorizedException("INVALID_CREDENTIALS","Email or password is incorrect"));
        if(!user.isActive() || !passwords.matches(req.password(),user.getPasswordHash())) throw new UnauthorizedException("INVALID_CREDENTIALS","Email or password is incorrect");
        return auth(user);
    }
    @Transactional(readOnly=true) public UserResponse getUser(Long id){return UserResponse.from(users.findById(id).orElseThrow(()->new NotFoundException("USER_NOT_FOUND","User "+id+" not found")));}
    @Transactional(readOnly=true) public UserResponse getDoctor(Long id){return UserResponse.from(users.findByIdAndRoleAndActiveTrue(id,UserRole.DOCTOR).orElseThrow(()->new NotFoundException("DOCTOR_NOT_FOUND","Doctor "+id+" not found")));}
    private AuthResponse auth(UserAccount user){return new AuthResponse(jwt.issue(user),"Bearer",jwt.expiresInSeconds(),UserResponse.from(user));}
}
