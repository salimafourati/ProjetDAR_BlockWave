package tn.fss.blockwave.desktop;

import static tn.fss.blockwave.desktop.BlockWaveApp.*;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import tn.fss.blockwave.common.*;

final class DeskActions {

  private final BlockWaveApp app;
  private String pendingFingerprint = "";
  private Map<String, Object> pendingBody;

  DeskActions(BlockWaveApp app) {
    this.app = app;
  }

  private Dialog<ButtonType> dialog(String title, Node body, String submit) {
    var dialog = new Dialog<ButtonType>();
    dialog.initOwner(app.stage);
    dialog.setTitle(title);
    dialog.setHeaderText(title);
    var pane = dialog.getDialogPane();
    pane
      .getStylesheets()
      .add(Objects.requireNonNull(getClass().getResource("/desk.css")).toExternalForm());
    pane.setContent(body);
    pane.getButtonTypes().add(ButtonType.CANCEL);
    if (submit != null) pane
      .getButtonTypes()
      .add(new ButtonType(submit, ButtonBar.ButtonData.OK_DONE));
    return dialog;
  }

  private boolean approve(String title, Node body, String action) {
    return dialog(title, body, action)
      .showAndWait()
      .map(b -> b.getButtonData() == ButtonBar.ButtonData.OK_DONE)
      .orElse(false);
  }

  private static long amount(String text, int scale) {
    String s = text.strip().replace(',', '.');
    if (!s.matches("[0-9]+(?:\\.[0-9]{1," + scale + "})?")) throw new IllegalArgumentException(
      "Montant ou précision invalide."
    );
    long n = new BigDecimal(s).movePointRight(scale).longValueExact();
    if (n <= 0 || n > 2_100_000_000_000_000L) throw new IllegalArgumentException(
      "Montant hors limites."
    );
    return n;
  }

  void trade(String side) {
    boolean send = side.equals("TRANSFER"),
      sell = side.equals("SELL"),
      limit = side.equals("LIMIT_BUY");
    if ((sell || send) && app.keys == null) {
      unlock(null);
      return;
    }
    var quantity = new TextField();
    quantity.setPromptText("0,01000000");
    var to = new TextField();
    to.setPromptText("40 caractères hexadécimaux");
    var price = new TextField();
    var fields = new VBox(9);
    if (send) fields.getChildren().addAll(label("Adresse de destination", "muted"), to);
    fields.getChildren().addAll(label("Montant en BTC", "muted"), quantity);
    if (limit) fields.getChildren().addAll(label("Cours limite en USD par BTC", "muted"), price);
    String heading = switch (side) {
      case "TRANSFER" -> "Envoyer des BTC";
      case "SELL" -> "Vendre des BTC";
      case "LIMIT_BUY" -> "Achat à cours limité";
      default -> "Acheter des BTC";
    };
    if (!approve(heading, fields, "Vérifier")) return;
    try {
      long sat = amount(quantity.getText(), 8),
        cents = limit ? amount(price.getText(), 2) : 0;
      String dest = send
        ? to.getText().strip().toLowerCase(Locale.ROOT)
        : sell
          ? Transaction.EXCHANGE
          : app.address;
      if (
        send && (!dest.matches("[0-9a-f]{40}") || dest.equals(app.address))
      ) throw new IllegalArgumentException("Adresse de destination invalide.");
      String fingerprint = String.join(
        "|",
        app.address,
        side,
        dest,
        Long.toString(sat),
        Long.toString(cents)
      );
      app.work(
        () -> app.api.post("/risk", Map.of("kind", limit ? "BUY" : side, "sats", sat)),
        risk -> {
          var summary = new VBox(
            7,
            label(heading + " · " + btc(sat), "heading"),
            label("Destination · " + dest, "body"),
            label("Exposition indicative · " + risk.path("score").asInt() + " / 100", "muted")
          );
          if (limit) summary.getChildren().add(label("Limite · " + usd(cents), "body"));
          if (
            !approve(
              "Vérifier l’opération",
              summary,
              send || sell ? "Signer et confirmer" : "Confirmer l’ordre"
            )
          ) return;
          if (!fingerprint.equals(pendingFingerprint) || pendingBody == null) {
            Map<String, Object> body = new HashMap<>();
            if (send || sell) {
              var tx = Transaction.unsigned(
                app.address,
                dest,
                sat,
                CryptoUtil.encodePublic(app.keys.getPublic())
              );
              tx.sign(app.keys.getPrivate());
              body.put("wire", tx.toWire());
            }
            if (!send) {
              body.put("side", side);
              body.put("sats", sat);
              body.put("limitCents", cents);
              body.put("requestId", UUID.randomUUID().toString());
            }
            pendingFingerprint = fingerprint;
            pendingBody = body;
          }
          var body = pendingBody;
          app.work(
            () -> app.api.post(send ? "/payments" : "/trades", body),
            res -> {
              pendingBody = null;
              app.say(
                (limit ? "Ordre enregistré · " : "En file de minage · ") +
                  shortId(res.path("id").asText())
              );
              app.refresh();
            },
            e -> {
              if (
                e instanceof DeskClient.Failure f && f.status >= 400 && f.status < 500
              ) pendingBody = null;
              app.error(e);
            }
          );
        },
        app::error
      );
    } catch (Exception e) {
      app.error(e);
    }
  }

  void cancel(String id) {
    if (
      approve(
        "Annuler l’ordre",
        label(shortId(id) + " · les USD réservés seront libérés.", "body"),
        "Annuler cet ordre"
      )
    ) app.work(
      () -> app.api.call("DELETE", "/orders/" + id, null),
      x -> {
        app.say("Ordre annulé.");
        app.refresh();
      },
      app::error
    );
  }

  void qr() {
    app.work(
      () -> app.api.request("GET", "/wallet/qr.png", null),
      raw -> {
        var image = new ImageView(new Image(new ByteArrayInputStream(raw)));
        image.setFitWidth(220);
        image.setPreserveRatio(true);
        dialog(
          "Recevoir des BTC",
          new VBox(
            12,
            image,
            label(app.address, "body"),
            button("Copier l’adresse", "neutral", this::copy)
          ),
          null
        ).showAndWait();
      },
      app::error
    );
  }

  void copy() {
    var content = new ClipboardContent();
    content.putString(app.address);
    Clipboard.getSystemClipboard().setContent(content);
    app.say("Adresse copiée.");
  }

  void unlock(Path imported) {
    if (imported == null && !LocalVault.exists(app.user)) {
      app.say("Importez le coffre .bw de ce portefeuille.");
      return;
    }
    var pass = new PasswordField();
    if (
      !approve(
        "Déverrouiller le coffre",
        new VBox(8, label("Mot de passe du coffre", "body"), pass),
        "Déverrouiller"
      )
    ) return;
    String password = pass.getText(),
      owner = app.user,
      address = app.address;
    pass.clear();
    app.work(
      () -> {
        String file = imported == null ? LocalVault.read(owner) : LocalVault.bounded(imported);
        var key = LocalVault.open(file, password);
        if (!LocalVault.address(key).equals(address)) throw new IllegalArgumentException(
          "Ce coffre appartient à une autre adresse."
        );
        if (imported != null) LocalVault.write(owner, file);
        return key;
      },
      key -> {
        app.keys = key;
        app.say("Clé déverrouillée.");
        app.render();
      },
      e -> app.say("Adresse, mot de passe ou coffre invalide.")
    );
  }

  void importKey() {
    var file = new FileChooser();
    file.setTitle("Importer un coffre chiffré");
    file.getExtensionFilters().add(new FileChooser.ExtensionFilter("Coffre BlockWave", "*.bw"));
    var selected = file.showOpenDialog(app.stage);
    if (selected != null) unlock(selected.toPath());
  }

  void backup() {
    if (!LocalVault.exists(app.user)) {
      app.say("Aucun coffre sur cet appareil.");
      return;
    }
    var f = new FileChooser();
    f.setTitle("Exporter le coffre chiffré");
    f.setInitialFileName(app.user + ".bw");
    var dest = f.showSaveDialog(app.stage);
    if (dest != null) {
      String owner = app.user;
      app.work(
        () -> Files.writeString(dest.toPath(), LocalVault.read(owner)),
        v -> app.say("Coffre chiffré exporté."),
        app::error
      );
    }
  }

  void report() {
    var today = LocalDate.now(ZoneOffset.UTC);
    var start = new DatePicker(today.minusDays(7));
    var end = new DatePicker(today);
    if (
      !approve(
        "Rapport de portefeuille",
        new VBox(
          8,
          label("Première date UTC", "muted"),
          start,
          label("Dernière date UTC", "muted"),
          end
        ),
        "Télécharger"
      )
    ) return;
    var from = start.getValue();
    var to = end.getValue();
    if (from == null || to == null || to.isBefore(from) || to.isAfter(from.plusDays(366))) {
      app.say("Période de rapport invalide.");
      return;
    }
    var f = new FileChooser();
    f.setInitialFileName("blockwave-rapport.xml");
    var dest = f.showSaveDialog(app.stage);
    if (dest != null) app.work(
      () ->
        Files.write(
          dest.toPath(),
          app.api.request("GET", "/reports/wallet?from=" + from + "&to=" + to, null)
        ),
      v -> app.say("Rapport SOAP enregistré."),
      app::error
    );
  }
}
