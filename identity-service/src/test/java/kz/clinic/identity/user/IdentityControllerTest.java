package kz.clinic.identity.user;
import kz.clinic.common.security.JwtTokens;
import kz.clinic.common.web.GlobalExceptionHandler;
import kz.clinic.identity.security.*;
import kz.clinic.identity.user.UserDtos.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import java.util.List;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@WebMvcTest({UserController.class,AuthController.class,PatientController.class,DoctorController.class,PatientInternalController.class,DoctorInternalController.class})
@Import({SecurityConfig.class,JwtService.class,MethodSecurityErrors.class,GlobalExceptionHandler.class})
@ActiveProfiles("test")
class IdentityControllerTest {
    private static final String SECRET="test-only-jwt-secret-12345678901234567890";
    private static final String INTERNAL="Bearer test-only-internal-token-12345678901234567890";
    @Autowired MockMvc mvc;
    @MockitoBean IdentityService service;
    private String token(long id,String role){return "Bearer "+new JwtTokens(SECRET).issue(id,"x@example.org",role,60);}
    private UserResponse patient(){return new UserResponse(7L,"x@example.org","P","Test",null,UserRole.PATIENT,null,true);}
    @Test void noTokenIs401EvenWithForgedHeaders() throws Exception {
        mvc.perform(get("/api/users/7").header("X-User-Id","7").header("X-User-Roles","ADMIN")).andExpect(status().isUnauthorized());
    }
    @Test void malformedTokenIs401() throws Exception {
        mvc.perform(get("/api/v1/users/7").header("Authorization","Bearer invalid")).andExpect(status().isUnauthorized());
    }
    @Test void wrongOwnerIs403() throws Exception {
        mvc.perform(get("/api/v1/users/7").header("Authorization",token(8,"PATIENT"))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
    @Test void selfCanReadProfile() throws Exception {
        when(service.getUser(7L)).thenReturn(patient());
        mvc.perform(get("/api/v1/users/7").header("Authorization",token(7,"PATIENT"))).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(7));
    }
    @Test void patientCannotListUsers() throws Exception {
        mvc.perform(get("/api/v1/users").header("Authorization",token(7,"PATIENT"))).andExpect(status().isForbidden());
    }
    @Test void adminCanSearchWithPagination() throws Exception {
        when(service.search(UserRole.PATIENT,true,"x",0,5)).thenReturn(new PageResponse<>(List.of(patient()),0,5,1,1));
        mvc.perform(get("/api/v1/users").param("role","PATIENT").param("active","true").param("q","x").param("size","5").header("Authorization",token(1,"ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }
    @Test void internalRequiresServiceToken() throws Exception {
        mvc.perform(get("/internal/patients/7")).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/patients/7").header("Authorization",token(1,"ADMIN"))).andExpect(status().isForbidden());
        when(service.getPatient(7L)).thenReturn(patient());
        mvc.perform(get("/internal/patients/7").header("Authorization",INTERNAL)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/7").header("Authorization",INTERNAL)).andExpect(status().isUnauthorized());
    }
    @Test void registrationReturns201AndLocation() throws Exception {
        when(service.registerPatient(any())).thenReturn(new AuthResponse("jwt","Bearer",60,patient()));
        mvc.perform(post("/api/v1/auth/register/patient").contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"x@example.org","password":"password123","firstName":"P","lastName":"Test"}
            """)).andExpect(status().isCreated()).andExpect(header().string("Location","/api/v1/users/7"));
    }
    @Test void invalidRegistrationReturns400() throws Exception {
        mvc.perform(post("/api/v1/auth/register/patient").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }
}
