package tn.fss.blockwave.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.net.http.WebSocket;
import java.security.KeyPair;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javafx.animation.*;
import javafx.application.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import tn.fss.blockwave.common.CryptoUtil;

public final class BlockWaveApp extends Application {

  final DeskClient api = new DeskClient();
  final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
    var t = new Thread(r, "blockwave-rest");
    t.setDaemon(true);
    return t;
  });
  Stage stage;
  String user,
    address,
    range = "1h",
    tab = "Accueil";
  KeyPair keys;
  private WebSocket events;
  private boolean loading, opening, dirty;
  private int generation, offset;
  private final Timeline timer = new Timeline(
    new KeyFrame(Duration.seconds(12), e -> {
      refresh();
      listen();
    })
  );
  private VBox content;
  private Label message, connection;
  private DeskActions actions;
  Snapshot data;
  long noticeId;

  record Snapshot(
    JsonNode wallet,
    JsonNode market,
    JsonNode recent,
    JsonNode history,
    JsonNode orders,
    JsonNode notices,
    JsonNode net
  ) {}

  record Login(String name, String address, KeyPair keys) {}

  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(
    "dd MMM, HH:mm",
    Locale.FRANCE
  ).withZone(ZoneId.systemDefault());

  static String when(String iso) {
    try {
      return TIME.format(Instant.parse(iso));
    } catch (Exception e) {
      return "—";
    }
  }

  static String btc(long n) {
    return BigDecimal.valueOf(n, 8).stripTrailingZeros().toPlainString().replace('.', ',') + " BTC";
  }

  static String usd(long cents) {
    var fmt = NumberFormat.getCurrencyInstance(Locale.FRANCE);
    fmt.setCurrency(Currency.getInstance("USD"));
    return fmt.format(BigDecimal.valueOf(cents, 2));
  }

  static String shortId(String id) {
    return id.length() > 17 ? id.substring(0, 8) + "…" + id.substring(id.length() - 6) : id;
  }

  static String stateLabel(String status) {
    return switch (status) {
      case "QUEUED" -> "En file de minage";
      case "MINED" -> "En réplication";
      case "CONFIRMED" -> "Confirmée";
      case "OPEN" -> "Ouvert";
      case "REJECTED" -> "Rejetée";
      case "CANCELLED" -> "Annulé";
      case "EXECUTED" -> "Exécuté";
      default -> status;
    };
  }

  static Label label(String text, String style) {
    var l = new Label(text);
    l.getStyleClass().add(style);
    l.setWrapText(true);
    return l;
  }

  static Button button(String name, String style, Runnable run) {
    var b = new Button(name);
    b.getStyleClass().add(style);
    b.setOnAction(e -> run.run());
    return b;
  }

  static HBox row(Node... nodes) {
    var h = new HBox(12, nodes);
    h.setAlignment(Pos.CENTER_LEFT);
    return h;
  }

  static VBox card(Node... nodes) {
    var box = new VBox(12, nodes);
    box.getStyleClass().add("panel");
    box.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(box, Priority.ALWAYS);
    return box;
  }

  static Region spacer() {
    Region s = new Region();
    HBox.setHgrow(s, Priority.ALWAYS);
    return s;
  }

  void scene(Parent root) {
    var sc = new Scene(
      root,
      Math.max(800, stage.getScene() == null ? 1080 : stage.getScene().getWidth()),
      Math.max(610, stage.getScene() == null ? 730 : stage.getScene().getHeight())
    );
    sc.getStylesheets().add(
      Objects.requireNonNull(getClass().getResource("/desk.css")).toExternalForm()
    );
    stage.setScene(sc);
  }

  public void start(Stage s) {
    stage = s;
    s.setTitle("BlockWave · Réseau privé");
    s.setMinWidth(800);
    s.setMinHeight(610);
    timer.setCycleCount(Animation.INDEFINITE);
    auth();
    s.show();
  }

  <T> void work(Callable<T> job, Consumer<T> success, Consumer<Exception> failed) {
    final int version = generation;
    io.execute(() -> {
      try {
        T result = job.call();
        Platform.runLater(() -> {
          if (version == generation) success.accept(result);
        });
      } catch (Exception ex) {
        Platform.runLater(() -> {
          if (version == generation) {
            if (user != null && ex instanceof DeskClient.Failure f && f.status == 401) {
              end();
              say("Session expirée. Reconnectez-vous.");
            } else failed.accept(ex);
          }
        });
      }
    });
  }

  void say(String text) {
    if (message != null) {
      message.setText(text);
      message.setManaged(!text.isEmpty());
      message.setVisible(!text.isEmpty());
    }
  }

  void error(Exception e) {
    say(e.getMessage() == null ? "Connexion au service interrompue." : e.getMessage());
  }

  void auth() {
    var name = new TextField();
    name.setPromptText("Identifiant");
    var pass = new PasswordField();
    pass.setPromptText("Mot de passe");
    var signup = new CheckBox("Créer un nouveau portefeuille");
    var submit = new Button("Se connecter");
    submit.getStyleClass().add("primary");
    submit.setDefaultButton(true);
    submit.setMaxWidth(Double.MAX_VALUE);
    signup.setOnAction(e ->
      submit.setText(signup.isSelected() ? "Créer le portefeuille" : "Se connecter")
    );
    message = label("", "message");
    say("");
    var form = card(
      label("BlockWave", "brand"),
      label("Votre portefeuille, en direct.", "title"),
      label("Accès au réseau privé · BTC et USD simulés", "muted"),
      label("Identifiant", "muted"),
      name,
      label("Mot de passe", "muted"),
      pass,
      signup,
      message,
      submit
    );
    form.setMaxWidth(460);
    var center = new StackPane(form);
    center.setPadding(new Insets(40));
    scene(center);
    submit.setOnAction(e -> {
      String u = name.getText().strip().toLowerCase(Locale.ROOT),
        p = pass.getText();
      boolean create = signup.isSelected();
      if (!u.matches("[a-z0-9_-]{3,40}") || p.isEmpty() || (create && p.length() < 12)) {
        say(
          "Identifiant de 3 à 40 caractères. Pour créer un compte, choisissez un mot de passe de 12 caractères minimum."
        );
        return;
      }
      submit.setDisable(true);
      say("Connexion…");
      work(
        () -> {
          KeyPair pair = null;
          if (create) {
            pair = LocalVault.prepare(u, p);
            String pub = CryptoUtil.encodePublic(pair.getPublic());
            api.post(
              "/auth/register",
              Map.of(
                "username",
                u,
                "password",
                p,
                "publicKey",
                pub,
                "proof",
                CryptoUtil.sign(pair.getPrivate(), "register|" + u + "|" + pub)
              )
            );
          }
          var auth = api.post("/auth/login", Map.of("username", u, "password", p));
          String a = auth.path("address").asText();
          if (pair == null && LocalVault.exists(u)) try {
            pair = LocalVault.open(LocalVault.read(u), p);
          } catch (Exception locked) {
            pair = null;
          }
          return new Login(u, a, pair != null && LocalVault.address(pair).equals(a) ? pair : null);
        },
        l -> {
          pass.clear();
          generation++;
          user = l.name;
          address = l.address;
          keys = l.keys;
          tab = "Accueil";
          offset = 0;
          noticeId = -1;
          actions = new DeskActions(this);
          shell();
          timer.play();
          refresh();
          listen();
        },
        ex -> {
          submit.setDisable(false);
          error(ex);
        }
      );
    });
  }

  void end() {
    generation++;
    timer.stop();
    if (events != null) events.abort();
    events = null;
    opening = false;
    loading = false;
    dirty = false;
    keys = null;
    data = null;
    user = null;
    actions = null;
    api.clear();
    auth();
  }

  private void listen() {
    if (user == null || events != null || opening) return;
    opening = true;
    int version = generation;
    work(
      () ->
        api.listen(
          evt ->
            Platform.runLater(() -> {
              if (version == generation) {
                if ("notice".equals(evt.path("type").asText())) say(
                  "Nouvelle confirmation sur votre portefeuille."
                );
                refresh();
              }
            }),
          () ->
            Platform.runLater(() -> {
              if (version == generation) {
                events = null;
                connection.setText("Reconnexion…");
              }
            })
        ),
      ws -> {
        opening = false;
        events = ws;
        connection.setText("●  En direct");
      },
      ex -> {
        opening = false;
        connection.setText("Actualisation périodique");
      }
    );
  }

  void refresh() {
    if (user == null) return;
    if (loading) {
      dirty = true;
      return;
    }
    loading = true;
    String r = range;
    int o = offset;
    work(
      () -> {
        var recent = api.get("/transactions?offset=0&limit=" + (o == 0 ? 21 : 4));
        return new Snapshot(
          api.get("/wallet"),
          api.get("/market?range=" + r),
          recent,
          o == 0 ? recent : api.get("/transactions?limit=21&offset=" + o),
          api.get("/orders"),
          api.get("/notifications"),
          api.get("/network")
        );
      },
      result -> {
        loading = false;
        if (r.equals(range) && o == offset) {
          data = result;
          if (!result.notices.isEmpty()) {
            long n = result.notices.get(0).path("id").asLong();
            if (noticeId >= 0 && n > noticeId) say(result.notices.get(0).path("message").asText());
            noticeId = n;
          }
          render();
        }
        if (dirty) {
          dirty = false;
          refresh();
        }
      },
      ex -> {
        loading = false;
        error(ex);
      }
    );
  }

  private void shell() {
    var rail = new VBox(10, label("BlockWave", "brand"));
    rail.getStyleClass().add("rail");
    rail.setPrefWidth(172);
    for (String name : List.of("Accueil", "Activité", "Trading", "Portefeuille", "Notifications")) {
      var b = button(name, "nav", () -> {
        tab = name;
        shell();
        render();
      });
      b.setMaxWidth(Double.MAX_VALUE);
      if (name.equals(tab)) b.getStyleClass().add("selected");
      rail.getChildren().add(b);
    }
    var fill = new Region();
    VBox.setVgrow(fill, Priority.ALWAYS);
    rail
      .getChildren()
      .addAll(
        fill,
        label("Réseau privé", "muted"),
        button("Déconnexion", "nav", () ->
          work(() -> api.call("POST", "/auth/logout", null), x -> end(), this::error)
        )
      );
    content = new VBox(16);
    content.setFillWidth(true);
    content.getStyleClass().add("content");
    connection = label(events == null ? "Connexion…" : "●  En direct", "live");
    var head = row(
      label(tab.equals("Accueil") ? "Vue d’ensemble" : tab, "title"),
      spacer(),
      label(user, "muted"),
      connection
    );
    head.setPadding(new Insets(20, 24, 6, 24));
    message = label("", "message");
    say("");
    var scroll = new ScrollPane(content);
    scroll.setFitToWidth(true);
    scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
    var body = new VBox(head, message, scroll);
    VBox.setVgrow(scroll, Priority.ALWAYS);
    var root = new BorderPane();
    root.setLeft(rail);
    root.setCenter(body);
    scene(root);
  }

  void render() {
    if (data == null || content == null) return;
    content.getChildren().clear();
    var w = data.wallet;
    switch (tab) {
      case "Accueil" -> {
        var balances = card(
          label("Disponible pour un envoi", "muted"),
          label(btc(w.path("sat").asLong() - w.path("heldSat").asLong()), "number"),
          row(
            button("Envoyer", "primary", () -> actions.trade("TRANSFER")),
            button("Recevoir", "neutral", actions::qr)
          )
        );
        var cash = card(
          label("Liquidités disponibles", "muted"),
          label(usd(w.path("cash").asLong() - w.path("heldCash").asLong()), "number"),
          label(
            "Réservés · " +
              btc(w.path("heldSat").asLong()) +
              "   /   " +
              usd(w.path("heldCash").asLong()),
            "muted"
          )
        );
        content.getChildren().addAll(row(balances, cash), chart(), transactions(data.recent, 4));
      }
      case "Activité" -> {
        var prev = button("Précédent", "neutral", () -> {
          offset -= 20;
          refresh();
        });
        prev.setDisable(offset == 0);
        var next = button("Suivant", "neutral", () -> {
          offset += 20;
          refresh();
        });
        next.setDisable(data.history.size() <= 20);
        content
          .getChildren()
          .addAll(
            transactions(data.history, 20),
            row(
              prev,
              label("Page " + (offset / 20 + 1), "muted"),
              next,
              spacer(),
              button("Rapport SOAP", "neutral", actions::report)
            )
          );
      }
      case "Trading" -> {
        var buttons = row(
          button("Acheter", "primary", () -> actions.trade("BUY")),
          button("Vendre", "neutral", () -> actions.trade("SELL")),
          button("Achat à cours limité", "neutral", () -> actions.trade("LIMIT_BUY"))
        );
        var list = card(label("Ordres limites", "heading"));
        if (data.orders.isEmpty()) list.getChildren().add(label("Aucun ordre limite.", "muted"));
        for (var o : data.orders) {
          var line = row(
            label(
              btc(o.path("sats").asLong()) + " à " + usd(o.path("limitCents").asLong()),
              "body"
            ),
            spacer(),
            label(stateLabel(o.path("status").asText()), "muted")
          );
          if ("OPEN".equals(o.path("status").asText())) line
            .getChildren()
            .add(button("Annuler", "neutral", () -> actions.cancel(o.path("id").asText())));
          list.getChildren().add(line);
        }
        content.getChildren().addAll(chart(), buttons, list);
      }
      case "Portefeuille" -> {
        var net = card(
          label("Réseau · bloc " + data.net.path("tip").path("height").asInt(), "heading")
        );
        for (var peer : data.net.path("peers"))
          net
            .getChildren()
            .add(
              label(
                peer.path("name").asText() +
                  "   ·   bloc " +
                  peer.path("height").asInt() +
                  "   ·   " +
                  when(peer.path("seenAt").asText()),
                "body"
              )
            );
        content
          .getChildren()
          .addAll(
            card(
              label("Adresse de réception", "heading"),
              label(address, "body"),
              row(
                button("QR Code", "primary", actions::qr),
                button("Copier", "neutral", actions::copy)
              )
            ),
            card(
              label("Clé de signature", "heading"),
              label(
                keys != null ? "Clé disponible sur cet appareil." : "Coffre verrouillé ou absent.",
                "muted"
              ),
              row(
                button("Déverrouiller", "neutral", () -> actions.unlock(null)),
                button("Importer", "neutral", actions::importKey),
                button("Exporter", "neutral", actions::backup)
              )
            ),
            net
          );
      }
      case "Notifications" -> {
        var news = card(label("Confirmations après réplication", "heading"));
        if (data.notices.isEmpty()) news
          .getChildren()
          .add(label("Aucune confirmation reçue.", "muted"));
        for (var n : data.notices)
          news
            .getChildren()
            .add(
              row(
                label(n.path("message").asText(), "body"),
                spacer(),
                label(when(n.path("createdAt").asText()), "muted")
              )
            );
        content.getChildren().add(news);
      }
    }
  }

  private VBox transactions(JsonNode rows, int max) {
    var box = card(label("Transactions", "heading"));
    if (rows.isEmpty()) box
      .getChildren()
      .add(label("Aucune opération sur ce portefeuille.", "muted"));
    int i = 0;
    for (var t : rows) {
      if (i++ >= max) break;
      boolean in = address.equals(t.path("recipient").asText());
      String kind = switch (t.path("kind").asText()) {
        case "BUY" -> "Achat";
        case "SELL" -> "Vente";
        default -> in ? "Réception" : "Envoi";
      };
      box
        .getChildren()
        .add(
          row(
            new VBox(
              label(kind, "body"),
              label(
                when(t.path("createdAt").asText()) + " · " + shortId(t.path("id").asText()),
                "muted"
              )
            ),
            spacer(),
            new VBox(
              label((in ? "+" : "−") + btc(t.path("sats").asLong()), in ? "live" : "body"),
              label(stateLabel(t.path("status").asText()), "muted")
            )
          )
        );
    }
    return box;
  }

  private VBox chart() {
    var market = data.market;
    var quote = market.path("quote");
    var x = new CategoryAxis();
    var y = new NumberAxis();
    y.setForceZeroInRange(false);
    y.setLabel("USD");
    x.setTickLabelsVisible(false);
    x.setTickMarkVisible(false);
    var plot = new LineChart<String, Number>(x, y);
    plot.setAnimated(false);
    plot.setCreateSymbols(market.path("points").size() < 2);
    plot.setLegendVisible(false);
    plot.setPrefHeight(205);
    plot.setMinHeight(130);
    var series = new XYChart.Series<String, Number>();
    for (var p : market.path("points"))
      series
        .getData()
        .add(new XYChart.Data<>(p.path("time").asText(), p.path("priceCents").asDouble() / 100.0));
    plot.getData().add(series);
    var periods = new ComboBox<String>();
    periods.getItems().addAll("1h", "1d", "7d");
    periods.setValue(range);
    periods.setOnAction(e -> {
      range = periods.getValue();
      refresh();
    });
    return card(
      row(label("Bitcoin / USD", "heading"), spacer(), periods),
      row(
        label(usd(quote.path("priceCents").asLong()), "number"),
        label(
          "COINGECKO".equals(quote.path("source").asText()) ? "CoinGecko" : "Cours simulé",
          "muted"
        )
      ),
      plot
    );
  }

  public void stop() {
    if (events != null) events.abort();
    timer.stop();
    io.shutdownNow();
  }

  public static void main(String[] args) {
    launch(args);
  }
}
