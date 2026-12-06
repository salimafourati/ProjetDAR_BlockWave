package tn.fss.blockwave.messaging;

import jakarta.jms.*;
import java.util.*;
import java.util.function.BiConsumer;
import javax.naming.*;

public final class Bus implements AutoCloseable {

  private final Context naming;
  private final Connection connection;

  public Bus() throws Exception {
    var env = new Hashtable<String, String>();

    env.put(
            Context.INITIAL_CONTEXT_FACTORY,
            "org.apache.activemq.jndi.ActiveMQInitialContextFactory"
    );

    env.put(Context.PROVIDER_URL, System.getenv("BROKER_URL"));
    env.put("queue.txPending", "tx.pending");
    env.put("topic.prixBtc", "prix.btc");
    env.put("topic.notifications", "notifications");

    naming = new InitialContext(env);

    var factory = (org.apache.activemq.ActiveMQConnectionFactory)
            naming.lookup("ConnectionFactory");

    var policy = factory.getRedeliveryPolicy();

    policy.setMaximumRedeliveries(-1);
    policy.setUseExponentialBackOff(true);
    policy.setMaximumRedeliveryDelay(5000);

    factory.getPrefetchPolicy().setQueuePrefetch(5);

    connection = factory.createConnection(
            System.getenv("BROKER_USER"),
            System.getenv("BROKER_PASSWORD")
    );

    connection.start();
  }

  private Destination destination(String name) throws NamingException {
    return (Destination) naming.lookup(name);
  }

  public void send(String name, String audience, String body)
          throws Exception {

    try (
            Session s = connection.createSession(
                    false, Session.AUTO_ACKNOWLEDGE
            );
            MessageProducer p = s.createProducer(destination(name))
    ) {
      TextMessage m = s.createTextMessage(body);

      m.setStringProperty(
              "user", audience == null ? "ALL" : audience
      );

      p.send(
              m,
              DeliveryMode.PERSISTENT,
              Message.DEFAULT_PRIORITY,
              0
      );
    }
  }

  @FunctionalInterface
  public interface Batch {
    void apply(List<String> ids) throws Exception;
  }

  public void mine(Batch batch) throws Exception {

    try (
            Session s = connection.createSession(
                    true, Session.SESSION_TRANSACTED
            );
            MessageConsumer q = s.createConsumer(
                    destination("txPending")
            )
    ) {
      while (!Thread.currentThread().isInterrupted()) {

        var head = q.receive(1000);

        if (head == null) continue;

        try {
          var ids = new ArrayList<String>();

          if (head instanceof TextMessage t)
            ids.add(t.getText());

          for (int i = 1; i < 5; i++) {

            var m = q.receiveNoWait();

            if (m == null) break;

            if (m instanceof TextMessage t)
              ids.add(t.getText());
          }

          batch.apply(ids);
          s.commit();

        } catch (Exception e) {
          s.rollback();
          throw e;
        }
      }
    }
  }

  public void subscribe(
          String name,
          BiConsumer<String, String> listener
  ) throws Exception {

    Session s = connection.createSession(
            false, Session.AUTO_ACKNOWLEDGE
    );

    var consumer = s.createConsumer(destination(name));

    consumer.setMessageListener(m -> {
      try {
        if (m instanceof TextMessage t)
          listener.accept(
                  t.getStringProperty("user"),
                  t.getText()
          );

      } catch (JMSException e) {
        throw new java.lang.IllegalStateException(e);
      }
    });
  }

  public void close() throws Exception {
    try {
      connection.close();
    } finally {
      naming.close();
    }
  }
}