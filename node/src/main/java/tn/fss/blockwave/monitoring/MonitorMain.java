package tn.fss.blockwave.monitoring;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import tn.fss.blockwave.common.Config;

/** Tableau de bord de supervision (console) : ecoute les heartbeats UDP et affiche l'etat de chaque composant. */
public class MonitorMain {

  private record Beat(long seen, int height) {}

  public static void main(String[] args) throws Exception {
    Map<String, Beat> beats = new ConcurrentHashMap<>();
    int port = Config.getInt("monitor.port");
    DatagramSocket socket = new DatagramSocket(port);

    Thread listener = new Thread(() -> {
      byte[] buf = new byte[512];
      while (true) {
        try {
          DatagramPacket p = new DatagramPacket(buf, buf.length);
          socket.receive(p);
          String[] f = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).split(
            "\\|"
          );
          if (f.length != 2 || !f[0].matches("[a-zA-Z0-9_-]{1,32}")) continue;
          beats.put(f[0], new Beat(System.currentTimeMillis(), Integer.parseInt(f[1])));
        } catch (NumberFormatException malformed) {
          continue;
        } catch (java.io.IOException e) {
          return;
        }
      }
    }, "udp-listener");
    listener.setDaemon(true);
    listener.start();

    System.out.println("Supervision UDP sur le port " + port + " (Ctrl+C pour quitter)");
    while (true) {
      Thread.sleep(2000);
      System.out.println("\n===== BlockWave : etat du systeme =====");
      for (Map.Entry<String, Beat> e : new TreeMap<>(beats).entrySet()) {
        long age = System.currentTimeMillis() - e.getValue().seen();
        String state = age < 4000 ? "EN LIGNE   " : "HORS LIGNE ";
        System.out.printf(
          "%-14s %s hauteur=%-4d dernier signal il y a %d s%n",
          e.getKey(),
          state,
          e.getValue().height(),
          age / 1000
        );
      }
    }
  }
}
