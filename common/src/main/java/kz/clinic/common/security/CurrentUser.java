package kz.clinic.common.security;

import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.web.Headers;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** Reads identity propagated by the gateway. Never accept these headers from a public client directly. */
public record CurrentUser(Long id, Set<String> roles) {
    public static CurrentUser from(HttpServletRequest request) {
        String rawId=request.getHeader(Headers.USER_ID);
        if(rawId==null || rawId.isBlank()) throw new ForbiddenException("IDENTITY_CONTEXT_MISSING","Authenticated user context is missing");
        try {
            Set<String> roles=Arrays.stream(request.getHeader(Headers.USER_ROLES)==null?new String[0]:request.getHeader(Headers.USER_ROLES).split(","))
                    .map(String::trim).filter(s->!s.isBlank()).collect(Collectors.toUnmodifiableSet());
            return new CurrentUser(Long.valueOf(rawId),roles);
        } catch(NumberFormatException ex) { throw new ForbiddenException("INVALID_IDENTITY_CONTEXT","Authenticated user id is invalid"); }
    }
    public void requireSelfOrAnyRole(Long resourceOwnerId, String... allowedRoles) {
        if(id.equals(resourceOwnerId)) return;
        if(Arrays.stream(allowedRoles).anyMatch(roles::contains)) return;
        throw new ForbiddenException("RESOURCE_NOT_OWNED","You do not have permission to access this resource");
    }
    public boolean hasRole(String role){return roles.contains(role);}
}
