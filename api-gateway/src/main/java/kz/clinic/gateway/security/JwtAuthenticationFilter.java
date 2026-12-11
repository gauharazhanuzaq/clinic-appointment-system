package kz.clinic.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/** Validates access JWTs at the public edge and propagates trusted identity headers downstream. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class JwtAuthenticationFilter implements WebFilter {
    private static final String USER_ID="X-User-Id", USER_ROLES="X-User-Roles";
    private final SecretKey key;
    public JwtAuthenticationFilter(@Value("${clinic.security.jwt-secret}") String secret){
        if(secret.getBytes(StandardCharsets.UTF_8).length<32) throw new IllegalArgumentException("JWT_SECRET must contain at least 32 bytes");
        this.key=new javax.crypto.spec.SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
    @Override public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain){
        String path=exchange.getRequest().getURI().getPath();
        if(!path.startsWith("/api/")) return chain.filter(exchange);
        String method=exchange.getRequest().getMethod().name();
        if(path.startsWith("/api/v1/")) path="/api/"+path.substring("/api/v1/".length());
        if(method.equals("OPTIONS")) return chain.filter(exchange);
        if(isPublic(path,method)) return chain.filter(exchange);
        String header=exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if(header==null || !header.startsWith("Bearer ")) return reject(exchange,HttpStatus.UNAUTHORIZED,"AUTHENTICATION_REQUIRED","Bearer token is required");
        try {
            var token=Jwts.parser().verifyWith(key).build().parseSignedClaims(header.substring(7));
            Claims claims=token.getPayload();
            if (!"HS256".equals(token.getHeader().getAlgorithm()) || claims.getExpiration()==null) throw new IllegalArgumentException("Invalid token");
            String userId=claims.getSubject();
            Object raw=claims.get("roles");
            List<?> roles=raw instanceof List<?> list?list:List.of();
            if(userId==null || Long.parseLong(userId)<=0 || roles.size()!=1 || !Set.of("PATIENT","DOCTOR","ADMIN").contains(roles.getFirst())) return reject(exchange,HttpStatus.UNAUTHORIZED,"INVALID_TOKEN","Token does not contain identity claims");
            List<String> roleNames=roles.stream().map(String::valueOf).toList();
            String denied=authorize(path,method,userId,roleNames);
            if(denied!=null) return reject(exchange,HttpStatus.FORBIDDEN,"ACCESS_DENIED",denied);
            ServerHttpRequest request=exchange.getRequest().mutate().headers(h->{h.set(USER_ID,userId);h.set(USER_ROLES,String.join(",",roleNames));}).build();
            return chain.filter(exchange.mutate().request(request).build());
        } catch(JwtException | IllegalArgumentException ex){
            return reject(exchange,HttpStatus.UNAUTHORIZED,"INVALID_TOKEN","Access token is invalid or expired");
        }
    }
    private boolean isPublic(String path,String method){
        return (method.equals("POST") && (path.equals("/api/auth/login") || path.equals("/api/auth/register/patient") || path.equals("/api/auth/register/doctor") || path.equals("/api/patients/register") || path.equals("/api/doctors/register")));
    }
    private String authorize(String path,String method,String userId,List<String> roles){
        Set<String> r=Set.copyOf(roles);
        if(path.equals("/api/users") && !r.contains("ADMIN")) return "Only administrators can list users";
        if(path.startsWith("/api/users/")) {
            String target=path.substring("/api/users/".length()).split("/")[0];
            if(!r.contains("ADMIN") && !userId.equals(target)) return "Users can access only their own profile";
        }
        if(path.startsWith("/api/patients/")) {
            String target=path.substring("/api/patients/".length()).split("/")[0];
            if(!target.equals("register") && !r.contains("ADMIN") && !r.contains("DOCTOR") && !(r.contains("PATIENT") && userId.equals(target))) return "Patient record belongs to another user";
        }
        if(path.startsWith("/api/doctors/")) {
            String target=path.substring("/api/doctors/".length()).split("/")[0];
            if(!target.equals("register") && !r.contains("ADMIN") && !r.contains("PATIENT") && !(r.contains("DOCTOR") && userId.equals(target))) return "Doctor record access is not permitted";
        }
        if(path.startsWith("/api/notifications") && !r.contains("ADMIN") && !r.contains("PATIENT") && !r.contains("DOCTOR")) return "Notification access is not permitted";
        if(path.startsWith("/api/appointments") && method.equals("POST") && !(r.contains("PATIENT")||r.contains("ADMIN"))) return "Only patients or administrators can create appointments";
        if(path.startsWith("/api/appointments") && Set.of("PUT","PATCH","DELETE").contains(method)
                && !(r.contains("PATIENT")||r.contains("DOCTOR")||r.contains("ADMIN"))) return "Appointment modification is not permitted";
        if(path.startsWith("/api/schedules") && !(r.contains("DOCTOR")||r.contains("ADMIN"))) return "Only doctors or administrators can manage schedules";
        if(path.startsWith("/api/rooms") && !(r.contains("ADMIN")||r.contains("DOCTOR"))) return "Only doctors or administrators can manage rooms";
        return null;
    }
    private Mono<Void> reject(ServerWebExchange exchange,HttpStatus status,String code,String message){
        exchange.getResponse().setStatusCode(status); exchange.getResponse().getHeaders().add("Content-Type","application/json");
        String path=exchange.getRequest().getURI().getRawPath().replace("\\", "\\\\").replace("\"", "\\\"");
        byte[] body=("{\"timestamp\":\""+java.time.Instant.now()+"\",\"status\":"+status.value()+",\"error\":\""+code+"\",\"message\":\""+message+"\",\"path\":\""+path+"\",\"details\":[]}").getBytes(StandardCharsets.UTF_8);
        if(status==HttpStatus.UNAUTHORIZED) exchange.getResponse().getHeaders().set("WWW-Authenticate","Bearer");
        return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(body)));
    }
}
