package tn.fss.blockwave.engine;

import java.io.File;
import java.util.List;
import org.apache.activemq.broker.*;
import org.apache.activemq.security.*;
import org.apache.activemq.store.kahadb.KahaDBPersistenceAdapter;

public final class BrokerMain {

  public static void main(String[] args) throws Exception {
    BrokerService b = new BrokerService();
    b.setBrokerName("blockwave");
    b.setPersistent(true);
    b.setUseJmx(false);
    b.setUseShutdownHook(true);
    var store = new KahaDBPersistenceAdapter();
    store.setDirectory(new File("/broker/data"));
    b.setPersistenceAdapter(store);
    var auth = new SimpleAuthenticationPlugin(
      List.of(new AuthenticationUser(Db.env("BROKER_USER"), Db.env("BROKER_PASSWORD"), "app"))
    );
    auth.setAnonymousAccessAllowed(false);
    b.setPlugins(new BrokerPlugin[] { auth });
    b.addConnector("tcp://0.0.0.0:61616?maximumConnections=96&wireFormat.maxFrameSize=1048576");
    b.start();
    b.waitUntilStopped();
  }
}
