package kz.clinic.common.web;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationLoggingFilter extends OncePerRequestFilter {
    private static final Logger log=LoggerFactory.getLogger(CorrelationLoggingFilter.class);
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
        String id=req.getHeader(Headers.CORRELATION_ID);
        if(id==null || !id.matches("[A-Za-z0-9._-]{1,64}")) id=UUID.randomUUID().toString();
        MDC.put("correlationId",id); res.setHeader(Headers.CORRELATION_ID,id);
        try {chain.doFilter(req,res);} finally {log.info("{} {} -> {} correlationId={}",req.getMethod(),req.getRequestURI(),res.getStatus(),id);MDC.remove("correlationId");}
    }
}
