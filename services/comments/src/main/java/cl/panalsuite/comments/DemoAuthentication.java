package cl.panalsuite.comments;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Component
class DemoAuthentication extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Basic ")) {
            String pair = decode(header.substring(6));
            for (DemoAccount account : DemoAccount.ALL) {
                if ((account.email() + ":Demo1234!").equals(pair)) {
                    request.setAttribute("actor", account);
                    chain.doFilter(request, response);
                    return;
                }
            }
        }
        response.setHeader("WWW-Authenticate", "Basic realm=\"PanalSuite demo\"");
        response.sendError(401);
    }

    private String decode(String value) {
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException invalidCredentials) {
            return null;
        }
    }
}
