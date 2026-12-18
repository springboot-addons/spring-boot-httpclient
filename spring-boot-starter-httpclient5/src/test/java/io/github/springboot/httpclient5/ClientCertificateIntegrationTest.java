package io.github.springboot.httpclient5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.apache.hc.client5.http.async.methods.SimpleHttpRequest;
import org.apache.hc.client5.http.async.methods.SimpleHttpResponse;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.async.CloseableHttpAsyncClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.github.springboot.httpclient5.core.config.HttpClient5Config;
import io.github.springboot.httpclient5.core.config.model.HostSslProperties;

@SpringBootTest(classes = Application.class, webEnvironment = WebEnvironment.NONE, properties = {
		"spring.httpclient5.request-config.default.retry-config.max-retries=0" })
class ClientCertificateIntegrationTest {

	private static final Path SSL_TEMP_DIR;
	private static final TestSslFixtures FIXTURES;
	private static final LocalMtlsServer CLIENT_CERTIFIED_SERVER;
	private static final LocalMtlsServer MISSING_CERT_SERVER;
	private static final LocalMtlsServer MISMATCHED_SERVER;
	private static final LocalMtlsServer MISMATCHED_SERVER_INSECURE;

	static {
		try {
			SSL_TEMP_DIR = Files.createTempDirectory("hc5-ssl-it-");
			FIXTURES = TestSslFixtures.create(SSL_TEMP_DIR);
			CLIENT_CERTIFIED_SERVER = LocalMtlsServer.start(FIXTURES.serverKeystore(), FIXTURES.serverTruststore());
			MISSING_CERT_SERVER = LocalMtlsServer.start(FIXTURES.serverKeystore(), FIXTURES.serverTruststore());
			MISMATCHED_SERVER = LocalMtlsServer.start(FIXTURES.mismatchedServerKeystore(),
					FIXTURES.serverTruststore());
			MISMATCHED_SERVER_INSECURE = LocalMtlsServer.start(FIXTURES.mismatchedServerKeystore(),
					FIXTURES.serverTruststore());
		} catch (Exception e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@DynamicPropertySource
	static void sslProperties(DynamicPropertyRegistry registry) {
		String keyStoreLocation = FIXTURES.clientKeystore().toUri().toString();

		String certifiedHost = CLIENT_CERTIFIED_SERVER.baseUrl();
		registry.add("spring.httpclient5.ssl.hosts.[" + certifiedHost + "].key-store.location",
				() -> keyStoreLocation);
		registry.add("spring.httpclient5.ssl.hosts.[" + certifiedHost + "].key-store.password",
				() -> TestSslFixtures.PASSWORD);
		registry.add("spring.httpclient5.ssl.hosts.[" + certifiedHost + "].trust-all", () -> "true");

		String missingCertHost = MISSING_CERT_SERVER.baseUrl();
		registry.add("spring.httpclient5.ssl.hosts.[" + missingCertHost + "].trust-all", () -> "true");

		String mismatchedHost = MISMATCHED_SERVER.baseUrl();
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedHost + "].key-store.location",
				() -> keyStoreLocation);
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedHost + "].key-store.password",
				() -> TestSslFixtures.PASSWORD);
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedHost + "].trust-all", () -> "true");

		String mismatchedInsecureHost = MISMATCHED_SERVER_INSECURE.baseUrl();
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedInsecureHost + "].key-store.location",
				() -> keyStoreLocation);
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedInsecureHost + "].key-store.password",
				() -> TestSslFixtures.PASSWORD);
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedInsecureHost + "].trust-all", () -> "true");
		registry.add("spring.httpclient5.ssl.hosts.[" + mismatchedInsecureHost
				+ "].insecure-hostname-verification", () -> "true");
	}

	@Autowired
	private CloseableHttpClient httpClient;

	@Autowired
	private CloseableHttpAsyncClient asyncHttpClient;

	@Autowired
	private HttpClient5Config config;

	@AfterAll
	static void cleanup() throws IOException {
		closeQuietly(CLIENT_CERTIFIED_SERVER, MISSING_CERT_SERVER, MISMATCHED_SERVER, MISMATCHED_SERVER_INSECURE);
		try (Stream<Path> paths = Files.walk(SSL_TEMP_DIR)) {
			paths.sorted(Comparator.reverseOrder()).forEach(path -> {
				try {
					Files.deleteIfExists(path);
				} catch (IOException ignored) {
				}
			});
		}
	}

	private static void closeQuietly(LocalMtlsServer... servers) {
		for (LocalMtlsServer server : servers) {
			try {
				server.close();
			} catch (IOException ignored) {
			}
		}
	}

	@Test
	void shouldBindSslHostsAndNormalizeKeys() {
		String certifiedHostKey = "https://127.0.0.1:" + CLIENT_CERTIFIED_SERVER.getPort();
		HostSslProperties certifiedHost = config.getSsl().getHosts().get(certifiedHostKey);
		assertNotNull(certifiedHost);
		assertTrue(certifiedHost.getTrustAll());

		String insecureHostKey = "https://127.0.0.1:" + MISMATCHED_SERVER_INSECURE.getPort();
		HostSslProperties insecureHost = config.getSsl().getHosts().get(insecureHostKey);
		assertNotNull(insecureHost);
		assertTrue(insecureHost.getInsecureHostnameVerification());
	}

	@Test
	void shouldPresentClientCertificateWithSyncClient() throws Exception {
		try (CloseableHttpResponse response = httpClient
				.execute(new HttpGet(CLIENT_CERTIFIED_SERVER.baseUrl() + "/"))) {
			assertEquals(200, response.getCode());
		}
	}

	@Test
	void shouldPresentClientCertificateWithAsyncClient() throws Exception {
		Future<SimpleHttpResponse> future = asyncHttpClient
				.execute(SimpleHttpRequest.create("GET", CLIENT_CERTIFIED_SERVER.baseUrl() + "/"), null);
		SimpleHttpResponse response = future.get(10, TimeUnit.SECONDS);
		assertEquals(200, response.getCode());
	}

	@Test
	void shouldFailWhenHostHasNoClientCertificate() {
		assertThrows(IOException.class, () -> {
			try (CloseableHttpResponse response = httpClient
					.execute(new HttpGet(MISSING_CERT_SERVER.baseUrl() + "/"))) {
				// expected to fail during TLS handshake
			}
		});
	}

	@Test
	void shouldFailAsyncWhenHostHasNoClientCertificate() {
		Future<SimpleHttpResponse> future = asyncHttpClient
				.execute(SimpleHttpRequest.create("GET", MISSING_CERT_SERVER.baseUrl() + "/"), null);
		assertThrows(ExecutionException.class, () -> future.get(10, TimeUnit.SECONDS));
	}

	@Test
	void shouldRejectMismatchedServerHostnameByDefault() {
		assertThrows(IOException.class, () -> {
			try (CloseableHttpResponse response = httpClient
					.execute(new HttpGet(MISMATCHED_SERVER.baseUrl() + "/"))) {
				// expected to fail hostname verification
			}
		});
	}

	@Test
	void shouldAllowMismatchedServerHostnameWhenExplicitlyDisabled() throws Exception {
		try (CloseableHttpResponse response = httpClient
				.execute(new HttpGet(MISMATCHED_SERVER_INSECURE.baseUrl() + "/"))) {
			assertEquals(200, response.getCode());
		}
	}
}
