package tn.fss.blockwave.monitoring;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.function.IntSupplier;
import tn.fss.blockwave.common.Config;

/** Envoie un "heartbeat" UDP toutes les secondes : nom|hauteur_de_chaine. UDP = leger, une perte n'est pas grave. */
public final class HeartbeatSender {

  private HeartbeatSender() {}

  public static void start(String name, IntSupplier height) {
    Thread t = new Thread(() -> {
      try (DatagramSocket socket = new DatagramSocket()) {
        InetAddress host = InetAddress.getByName(Config.get("monitor.host"));
        int port = Config.getInt("monitor.port");
        while (true) {
          byte[] data = (name + "|" + height.getAsInt()).getBytes(StandardCharsets.UTF_8);
          socket.send(new DatagramPacket(data, data.length, host, port));
          Thread.sleep(1000);
        }
      } catch (InterruptedException ignored) {
      } catch (Exception e) {
        System.err.println("[heartbeat] " + e.getMessage());
      }
    }, "heartbeat-" + name);
    t.setDaemon(true);
    t.start();
  }
}
