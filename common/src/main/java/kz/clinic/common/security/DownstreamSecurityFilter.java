package kz.clinic.common.security;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import kz.clinic.common.web.Headers;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.*;
public final class DownstreamSecurityFilter extends OncePerRequestFilter {
    private final JwtTokens tokens;
    private final String internal;
    public DownstreamSecurityFilter(String key,String internal){
        this.tokens=new JwtTokens(key); this.internal=internal;
        if(internal.length()<32 || internal.equals(key)) throw new IllegalArgumentException("Invalid internal credential");
    }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws IOException,ServletException {
        String path=req.getServletPath();
        if(path==null || path.isEmpty()) path=req.getRequestURI().substring(req.getContextPath().length());
        path=path.replaceAll(";[^/]*", "");
        String header=req.getHeader("Authorization");
        if(path.startsWith("/internal/")) {
            if(!JwtTokens.internalMatches(header,internal)) { SecurityResponses.write(req,res,401,"AUTHENTICATION_REQUIRED"); return; }
            chain.doFilter(req,res); return;
        }
        if(!path.equals("/api") && !path.startsWith("/api/")) {chain.doFilter(req,res);return;}
        CurrentUser actor;
        try {
            if(header==null || !header.startsWith("Bearer ")) throw new IllegalArgumentException("Missing bearer");
            actor=tokens.verify(header.substring(7));
        } catch(JwtException|IllegalArgumentException ex){SecurityResponses.write(req,res,401,"AUTHENTICATION_REQUIRED");return;}
        String role=actor.roles().iterator().next();
        String rulePath=path.startsWith("/api/v1/") ? "/api/"+path.substring("/api/v1/".length()) : path;   // v1 and the old path follow the same rules
        if((rulePath.startsWith("/api/rooms")||rulePath.startsWith("/api/schedules")) && !Set.of("DOCTOR","ADMIN").contains(role)
          || (rulePath.startsWith("/api/appointments") && "POST".equals(req.getMethod()) && !Set.of("PATIENT","ADMIN").contains(role))) {
            SecurityResponses.write(req,res,403,"ACCESS_DENIED");return;
        }
        // Never allow a caller to supply an identity context; derive it from the verified JWT.
        HttpServletRequest wrapped=new HttpServletRequestWrapper(req){
            @Override public String getHeader(String name){
                if(Headers.USER_ID.equalsIgnoreCase(name)) return actor.id().toString();
                if(Headers.USER_ROLES.equalsIgnoreCase(name)) return role;
                return super.getHeader(name);
            }
            @Override public Enumeration<String> getHeaders(String name){
                if(Headers.USER_ID.equalsIgnoreCase(name)||Headers.USER_ROLES.equalsIgnoreCase(name)) return Collections.enumeration(List.of(getHeader(name)));
                return super.getHeaders(name);
            }
            @Override public Enumeration<String> getHeaderNames(){
                var names=new ArrayList<>(Collections.list(super.getHeaderNames()));
                names.removeIf(n->Headers.USER_ID.equalsIgnoreCase(n)||Headers.USER_ROLES.equalsIgnoreCase(n));
                names.add(Headers.USER_ID);names.add(Headers.USER_ROLES);return Collections.enumeration(names);
            }
        };
        chain.doFilter(wrapped,res);
    }
}
