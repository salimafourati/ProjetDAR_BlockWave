package tn.fss.blockwave.engine;

import java.rmi.registry.*;
import java.util.*;
import java.util.concurrent.*;
import tn.fss.blockwave.common.*;
import tn.fss.blockwave.messaging.Bus;
import tn.fss.blockwave.monitoring.HeartbeatSender;
import tn.fss.blockwave.node.PeerTransport;

public final class EngineMain {

  private static void run(Runnable work) {
    try {
      work.run();
    } catch (Exception e) {
      System.err.println("Tâche différée : " + e.getMessage());
    }
  }

  public static void main(String[] args) throws Exception {
    var db = new Db();
    var keys = Keys.load();
    var bus = new Bus();
    var auth = new Auth(db);
    var pay = new Payments(db, auth, keys);
    var trade = new Trades(pay);
    var wallet = new Wallets(db, auth);
    var mining = new Mining(
      db,
      CryptoUtil.encodePublic(keys.getPublic()),
      bus,
      List.of(Db.env("NODE_PEERS").split(",")),
      new PeerTransport(Db.env("PEER_SECRET"))
    );
    Registry reg = LocateRegistry.createRegistry(1099);
    reg.rebind("AuthService", auth);
    reg.rebind("PaymentService", pay);
    reg.rebind("TradingService", trade);
    reg.rebind("WalletService", wallet);
    new Thread(() -> {
      while (!Thread.currentThread().isInterrupted()) {
        try {
          bus.mine(mining::mine);
        } catch (Exception e) {
          System.err.println("Mineur en reprise : " + e.getMessage());
          try {
            Thread.sleep(1500);
          } catch (InterruptedException stop) {
            return;
          }
        }
      }
    }, "mining").start();
    var tasks = Executors.newScheduledThreadPool(4);
    var feed = new Market(db);
    tasks.scheduleWithFixedDelay(() -> run(mining::dispatch), 0, 200, TimeUnit.MILLISECONDS);
    tasks.scheduleWithFixedDelay(() -> run(mining::replicate), 1, 1, TimeUnit.SECONDS);
    tasks.scheduleWithFixedDelay(() -> run(feed::tick), 0, 5, TimeUnit.SECONDS);
    tasks.scheduleWithFixedDelay(() -> run(trade::match), 1, 3, TimeUnit.SECONDS);
    HeartbeatSender.start("engine", wallet::getChainHeight);
    Runtime.getRuntime().addShutdownHook(
      new Thread(() -> {
        tasks.shutdownNow();
        try {
          bus.close();
        } catch (Exception ignored) {}
        db.close();
      })
    );
    System.out.println("BlockWave · registre RMI prêt.");
    Thread.currentThread().join();
  }
}
