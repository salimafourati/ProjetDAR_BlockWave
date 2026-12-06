package tn.fss.blockwave.node;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import tn.fss.blockwave.monitoring.HeartbeatSender;

public final class NodeMain {

  public static void main(String[] args) throws Exception {
    var replica = new Replica(
      Path.of(System.getenv("NODE_DATA")),
      Files.readString(Path.of(System.getenv("ISSUER_PUBLIC"))).trim()
    );
    var tcp = new PeerTransport(System.getenv("PEER_SECRET"));
    String peer = System.getenv("SIBLING");
    var sync = Executors.newSingleThreadScheduledExecutor();
    if (peer != null && !peer.isBlank()) sync.scheduleWithFixedDelay(
      () -> {
        try {
          replica.catchUp(tcp, peer);
        } catch (Exception e) {
          System.err.println("Rattrapage TCP: " + e.getMessage());
        }
      },
      8,
      12,
      TimeUnit.SECONDS
    );
    HeartbeatSender.start(System.getenv().getOrDefault("NODE_NAME", "node"), replica::height);
    var workers = new ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32));
    try (
      var server = new ServerSocket(
        Integer.parseInt(System.getenv().getOrDefault("NODE_PORT", "9001"))
      )
    ) {
      while (true) {
        var socket = server.accept();
        socket.setSoTimeout(4000);
        try {
          workers.execute(() -> {
            try (socket) {
              String msg = tcp.read(socket);
              int cut = msg.indexOf('\n');
              if (cut == 36) tcp.write(
                socket,
                msg.substring(0, cut + 1) + replica.command(msg.substring(cut + 1))
              );
            } catch (Exception e) {
              System.err.println("Trame rejetée: " + e.getMessage());
            }
          });
        } catch (RejectedExecutionException e) {
          socket.close();
        }
      }
    }
  }
}
