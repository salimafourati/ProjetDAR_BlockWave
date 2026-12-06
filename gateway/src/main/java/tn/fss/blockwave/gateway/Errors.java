package tn.fss.blockwave.gateway;

import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tn.fss.blockwave.common.ServiceException;

@RestControllerAdvice
public class Errors {

  @ExceptionHandler(ServiceException.class)
  ResponseEntity<?> business(ServiceException e) {
    return ResponseEntity.unprocessableEntity().body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<?> invalid(IllegalArgumentException e) {
    return ResponseEntity.badRequest().body(Map.of("error", "Saisie invalide."));
  }

  @ExceptionHandler({
    java.rmi.RemoteException.class,
    javax.naming.NamingException.class,
    java.io.IOException.class,
    org.springframework.dao.DataAccessException.class
  })
  ResponseEntity<?> unavailable(Exception e) {
    return ResponseEntity.status(503).body(
      Map.of("error", "Service temporairement indisponible. Réessayez.")
    );
  }
}
