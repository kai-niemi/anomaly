package se.cloudneutral.anomaly.it;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Fails an integration test class before its Spring context starts if the test database
 * (CockroachDB on localhost:26257 unless {@code anomaly.it.url} says otherwise) does not accept connections.
 * The probe runs once per JVM.
 */
public class InfrastructureCheckExtension implements BeforeAllCallback {
    private static final int TIMEOUT_MILLIS = 2_000;

    private static final Pattern HOST_PORT = Pattern.compile("//([^:/]+):(\\d+)/");

    private static final ExtensionContext.Namespace NAMESPACE
            = ExtensionContext.Namespace.create(InfrastructureCheckExtension.class);

    @Override
    public void beforeAll(ExtensionContext context) {
        String failure = context.getRoot().getStore(NAMESPACE)
                .computeIfAbsent("result", key -> probe(), String.class);
        if (!failure.isEmpty()) {
            throw new IllegalStateException(failure);
        }
    }

    private static String probe() {
        String url = System.getProperty("anomaly.it.url", IntegrationTest.DEFAULT_URL);
        Matcher matcher = HOST_PORT.matcher(url);
        if (!matcher.find()) {
            return "Can't read host and port from " + url;
        }
        String host = matcher.group(1);
        int port = Integer.parseInt(matcher.group(2));
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), TIMEOUT_MILLIS);
            return "";
        } catch (IOException e) {
            return "Test database is not reachable on %s:%d. For CockroachDB, run scripts/docker-up.sh first."
                    .formatted(host, port);
        }
    }
}
