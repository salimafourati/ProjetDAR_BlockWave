package tn.fss.blockwave.node;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class PeerTransport {

  private final byte[] secret;

  public PeerTransport(String hexKey) {
    secret = HexFormat.of().parseHex(hexKey);
    if (secret.length < 32) throw new IllegalArgumentException(
      "Le secret TCP doit contenir 32 octets"
    );
  }

  private byte[] tag(byte[] body) throws IOException {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret, "HmacSHA256"));
      return mac.doFinal(body);
    } catch (GeneralSecurityException e) {
      throw new IOException(e);
    }
  }

  public String read(Socket socket) throws IOException {
    var in = new DataInputStream(socket.getInputStream());
    int count = in.readInt();
    if (count < 1 || count > 20_000) throw new IOException("Trame invalide");
    byte[] body = in.readNBytes(count),
      mac = in.readNBytes(32);
    if (body.length != count || !MessageDigest.isEqual(tag(body), mac)) throw new IOException(
      "Trame non authentifiée"
    );
    return new String(body, StandardCharsets.UTF_8);
  }

  public void write(Socket socket, String data) throws IOException {
    byte[] body = data.getBytes(StandardCharsets.UTF_8);
    if (body.length > 20_000) throw new IOException("Trame trop longue");
    var out = new DataOutputStream(socket.getOutputStream());
    out.writeInt(body.length);
    out.write(body);
    out.write(tag(body));
    out.flush();
  }

  public String request(String hostPort, String command) throws IOException {
    String[] hp = hostPort.split(":", 2);
    String nonce = UUID.randomUUID().toString();
    try (Socket s = new Socket()) {
      s.connect(new InetSocketAddress(hp[0], Integer.parseInt(hp[1])), 1500);
      s.setSoTimeout(4000);
      write(s, nonce + "\n" + command);
      String response = read(s),
        prefix = nonce + "\n";
      if (!response.startsWith(prefix)) throw new IOException("Réponse TCP inattendue");
      return response.substring(prefix.length());
    }
  }
}
