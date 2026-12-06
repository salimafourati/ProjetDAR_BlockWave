package tn.fss.blockwave.reporting;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tn.fss.blockwave.common.*;

@Component
public class ReportAccess extends OncePerRequestFilter {

  protected void doFilterInternal(
    HttpServletRequest req,
    HttpServletResponse res,
    FilterChain chain
  ) throws IOException, ServletException {
    if (req.getMethod().equals("POST") && req.getRequestURI().startsWith("/soap")) {
      String h = req.getHeader("Authorization");
      if (h == null || !h.matches("Bearer [0-9a-f]{64}")) {
        res.sendError(401);
        return;
      }
      try {
        req.setAttribute(
          "wallet",
          Config.lookup("AuthService", AuthService.class).addressOf(h.substring(7))
        );
      } catch (ServiceException e) {
        res.sendError(401);
        return;
      } catch (Exception e) {
        res.sendError(503);
        return;
      }
    }
    chain.doFilter(req, res);
  }
}
