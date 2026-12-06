package tn.fss.blockwave.gateway;

import javax.naming.NamingException;
import org.springframework.stereotype.Component;
import tn.fss.blockwave.common.*;

@Component
public class RemoteApi {

  public AuthService auth() throws NamingException {
    return Config.lookup("AuthService", AuthService.class);
  }

  public PaymentService pay() throws NamingException {
    return Config.lookup("PaymentService", PaymentService.class);
  }

  public TradingService trade() throws NamingException {
    return Config.lookup("TradingService", TradingService.class);
  }

  public WalletService wallet() throws NamingException {
    return Config.lookup("WalletService", WalletService.class);
  }
}
