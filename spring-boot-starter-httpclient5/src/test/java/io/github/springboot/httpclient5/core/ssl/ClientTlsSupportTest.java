package io.github.springboot.httpclient5.core.ssl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.apache.hc.core5.http.HttpHost;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mock.env.MockEnvironment;

import io.github.springboot.httpclient5.TestSslFixtures;
import io.github.springboot.httpclient5.core.config.HttpClient5Config;
import io.github.springboot.httpclient5.core.config.model.HostSslProperties;
import io.github.springboot.httpclient5.core.config.model.KeyStoreProperties;

class ClientTlsSupportTest {

	private static TestSslFixtures fixtures;

	@BeforeAll
	static void generateFixtures(@TempDir Path tempDir) {
		fixtures = TestSslFixtures.create(tempDir);
	}

	private static HttpClient5Config config() {
		HttpClient5Config config = new HttpClient5Config();
		config.setEnv(new MockEnvironment());
		config.setAutoconfig(false);
		return config;
	}

	private static KeyStoreProperties keyStore(Path location, String password) {
		KeyStoreProperties properties = new KeyStoreProperties();
		properties.setLocation(new FileSystemResource(location));
		properties.setPassword(password);
		return properties;
	}

	@Test
	void shouldNotBeConfiguredWhenSslPropertiesAreEmpty() {
		HttpClient5Config config = config();
		config.init();

		ClientTlsSupport support = new ClientTlsSupport(config);

		assertFalse(support.isConfigured());
		assertNotNull(support.getTlsStrategy());
	}

	@Test
	void shouldFailWhenKeyStoreLocationIsMissing() {
		HttpClient5Config config = config();
		config.getSsl().setKeyStore(new KeyStoreProperties());

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> new ClientTlsSupport(config));
		assertTrue(exception.getMessage().contains("spring.httpclient5.ssl.key-store.location"));
	}

	@Test
	void shouldFailWhenKeyStoreResourceDoesNotExist() {
		HttpClient5Config config = config();
		HostSslProperties host = new HostSslProperties();
		KeyStoreProperties keyStore = new KeyStoreProperties();
		keyStore.setLocation(new ClassPathResource("certs/missing.p12"));
		keyStore.setPassword(TestSslFixtures.PASSWORD);
		host.setKeyStore(keyStore);
		config.getSsl().getHosts().put("https://api.example.com", host);
		config.init();

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> new ClientTlsSupport(config));
		assertTrue(exception.getMessage().contains("https://api.example.com:443"));
		assertTrue(exception.getMessage().contains("was not found"));
	}

	@Test
	void shouldFailWhenKeyStorePasswordIsWrongAndNotLeakIt() {
		HttpClient5Config config = config();
		KeyStoreProperties keyStore = keyStore(fixtures.clientKeystore(), "wrong-password");
		config.getSsl().setKeyStore(keyStore);

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> new ClientTlsSupport(config));
		assertFalse(exception.getMessage().contains("wrong-password"));
		assertFalse(exception.getMessage().contains(TestSslFixtures.PASSWORD));
	}

	@Test
	void shouldFailWhenHostKeyStoreHasNoLocation() {
		HttpClient5Config config = config();
		HostSslProperties host = new HostSslProperties();
		host.setKeyStore(new KeyStoreProperties());
		config.getSsl().getHosts().put("https://api.example.com", host);
		config.init();

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> new ClientTlsSupport(config));
		assertTrue(exception.getMessage().contains(
				"spring.httpclient5.ssl.hosts.https://api.example.com:443.key-store.location"));
	}

	@Test
	void shouldLoadPkcs12WithSingleKeyAutoSelected() {
		HttpClient5Config config = config();
		HostSslProperties host = new HostSslProperties();
		host.setKeyStore(keyStore(fixtures.clientKeystore(), TestSslFixtures.PASSWORD));
		config.getSsl().getHosts().put("https://api.example.com", host);
		config.init();

		ClientTlsSupport support = new ClientTlsSupport(config);

		assertTrue(support.isConfigured());
		assertNotNull(support.getTlsStrategy());
	}

	@Test
	void shouldLoadJksKeyStore() {
		HttpClient5Config config = config();
		KeyStoreProperties keyStore = keyStore(fixtures.clientJksKeystore(), TestSslFixtures.PASSWORD);
		keyStore.setType("JKS");
		config.getSsl().setKeyStore(keyStore);

		ClientTlsSupport support = new ClientTlsSupport(config);

		assertTrue(support.isConfigured());
	}

	@Test
	void shouldRequireAliasWhenSeveralPrivateKeysAndAcceptConfiguredAlias() {
		HttpClient5Config ambiguousConfig = config();
		KeyStoreProperties ambiguous = keyStore(fixtures.multiKeyKeystore(), TestSslFixtures.PASSWORD);
		ambiguousConfig.getSsl().setKeyStore(ambiguous);

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> new ClientTlsSupport(ambiguousConfig));
		assertTrue(exception.getMessage().contains("key-a"));
		assertTrue(exception.getMessage().contains("key-b"));
		assertTrue(exception.getMessage().contains("key-alias"));

		HttpClient5Config selectedConfig = config();
		KeyStoreProperties selected = keyStore(fixtures.multiKeyKeystore(), TestSslFixtures.PASSWORD);
		selected.setKeyAlias("key-b");
		selectedConfig.getSsl().setKeyStore(selected);

		ClientTlsSupport support = new ClientTlsSupport(selectedConfig);
		assertTrue(support.isConfigured());
	}

	@Test
	void shouldRejectUnknownAliasWithAvailableAliases() {
		HttpClient5Config config = config();
		KeyStoreProperties keyStore = keyStore(fixtures.multiKeyKeystore(), TestSslFixtures.PASSWORD);
		keyStore.setKeyAlias("missing");
		config.getSsl().setKeyStore(keyStore);

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> new ClientTlsSupport(config));
		assertTrue(exception.getMessage().contains("missing"));
		assertTrue(exception.getMessage().contains("key-a"));
		assertTrue(exception.getMessage().contains("key-b"));
	}

	@Test
	void shouldInheritGlobalKeyStoreForHostOverride() {
		HttpClient5Config config = config();
		config.getSsl().setKeyStore(keyStore(fixtures.clientKeystore(), TestSslFixtures.PASSWORD));
		HostSslProperties host = new HostSslProperties();
		host.setTrustAll(true);
		host.setInsecureHostnameVerification(true);
		config.getSsl().getHosts().put("https://api.example.com", host);
		config.init();

		ClientTlsSupport support = new ClientTlsSupport(config);

		assertTrue(support.isConfigured());
	}

	@Test
	void shouldBuildHostLookupKeysWithDefaultPort() {
		assertEquals("https://api.example.com:443",
				ConfigurableClientTlsStrategy.resolveHostKey(new HttpHost("https", "api.example.com", -1)));
		assertEquals("https://api.example.com:8443",
				ConfigurableClientTlsStrategy.resolveHostKey(new HttpHost("https", "api.example.com", 8443)));
		assertEquals("https://api.example.com:443",
				ConfigurableClientTlsStrategy.hostKey("https", "api.example.com", -1));
	}
}
