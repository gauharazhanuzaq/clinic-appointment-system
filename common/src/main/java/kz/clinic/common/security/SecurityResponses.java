package kz.clinic.common.security;
import jakarta.servlet.http.*;
import kz.clinic.common.error.ApiError;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
public final class SecurityResponses {
    private SecurityResponses() {}
    private static final JsonMapper JSON=JsonMapper.builder().build();
    public static void write(HttpServletRequest req,HttpServletResponse res,int status,String code) throws IOException {
        res.setStatus(status); res.setContentType("application/json");
        if(status==401) res.setHeader("WWW-Authenticate","Bearer");
        JSON.writeValue(res.getWriter(),new ApiError(Instant.now(),status,code,status==401?"Authentication required or invalid token":"Access denied",req.getRequestURI(),List.of()));
    }
}
