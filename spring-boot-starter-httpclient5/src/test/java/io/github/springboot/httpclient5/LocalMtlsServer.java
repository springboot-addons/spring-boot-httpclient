package io.github.springboot.httpclient5;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;

/**
 * Local HTTPS server requiring a client certificate.
 */
public final class LocalMtlsServer implements AutoCloseable {

	private final HttpsServer server;
	private final ExecutorService executor;
	private final int port;

	private LocalMtlsServer(HttpsServer server, ExecutorService executor, int port) {
		this.server = server;
		this.executor = executor;
		this.port = port;
	}

	public static LocalMtlsServer start(Path serverKeystore, Path serverTruststore) throws Exception {
		SSLContext sslContext = buildServerSslContext(serverKeystore, serverTruststore);
		HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
			@Override
			public void configure(HttpsParameters params) {
				SSLParameters sslParameters = getSSLContext().getDefaultSSLParameters();
				sslParameters.setNeedClientAuth(true);
				params.setSSLParameters(sslParameters);
			}
		});
		server.createContext("/", exchange -> {
			byte[] response = "ok".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, response.length);
			try (OutputStream outputStream = exchange.getResponseBody()) {
				outputStream.write(response);
			}
		});
		ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "test-mtls-server");
			thread.setDaemon(true);
			return thread;
		});
		server.setExecutor(executor);
		server.start();
		return new LocalMtlsServer(server, executor, server.getAddress().getPort());
	}

	private static SSLContext buildServerSslContext(Path serverKeystore, Path serverTruststore)
			throws Exception {
		KeyStore keyStore = KeyStore.getInstance("PKCS12");
		try (InputStream inputStream = Files.newInputStream(serverKeystore)) {
			keyStore.load(inputStream, TestSslFixtures.PASSWORD.toCharArray());
		}
		KeyManagerFactory keyManagerFactory = KeyManagerFactory
				.getInstance(KeyManagerFactory.getDefaultAlgorithm());
		keyManagerFactory.init(keyStore, TestSslFixtures.PASSWORD.toCharArray());

		KeyStore trustStore = KeyStore.getInstance("PKCS12");
		try (InputStream inputStream = Files.newInputStream(serverTruststore)) {
			trustStore.load(inputStream, TestSslFixtures.PASSWORD.toCharArray());
		}
		TrustManagerFactory trustManagerFactory = TrustManagerFactory
				.getInstance(TrustManagerFactory.getDefaultAlgorithm());
		trustManagerFactory.init(trustStore);

		SSLContext sslContext = SSLContext.getInstance("TLS");
		sslContext.init(keyManagerFactory.getKeyManagers(), trustManagerFactory.getTrustManagers(), null);
		return sslContext;
	}

	public int getPort() {
		return port;
	}

	public String baseUrl() {
		return "https://127.0.0.1:" + port;
	}

	@Override
	public void close() throws IOException {
		server.stop(0);
		executor.shutdownNow();
	}
}
