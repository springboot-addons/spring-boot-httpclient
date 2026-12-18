package io.github.springboot.httpclient5.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

import io.github.springboot.httpclient5.core.config.model.HostSslProperties;
import io.github.springboot.httpclient5.core.config.model.KeyStoreProperties;

class SslPropertiesBindingTest {

	@Test
	void shouldBindSslPropertiesNormalizeHostKeysAndMaskSecrets() {
		MockEnvironment environment = new MockEnvironment();
		environment.setProperty("app.partner", "https://api.partner-a.com");
		environment.setProperty("spring.httpclient5.ssl.key-store.location", "classpath:certs/default.p12");
		environment.setProperty("spring.httpclient5.ssl.key-store.password", "global-secret");
		environment.setProperty("spring.httpclient5.ssl.key-store.key-password", "global-key-secret");
		environment.setProperty("spring.httpclient5.ssl.hosts.[${app.partner}].key-store.location",
				"file:/etc/certs/partner-a.p12");
		environment.setProperty("spring.httpclient5.ssl.hosts.[${app.partner}].key-store.password",
				"partner-secret");
		environment.setProperty("spring.httpclient5.ssl.hosts.[${app.partner}].key-store.key-alias", "partner-a");
		environment.setProperty("spring.httpclient5.ssl.hosts.[https://sandbox.partner-b.com].trust-all", "true");
		environment.setProperty(
				"spring.httpclient5.ssl.hosts.[https://sandbox.partner-b.com].insecure-hostname-verification",
				"true");

		HttpClient5Config config = Binder.get(environment)
				.bind("spring.httpclient5", HttpClient5Config.class)
				.orElseGet(HttpClient5Config::new);
		config.setEnv(environment);
		config.setAutoconfig(false);
		config.init();

		assertNotNull(config.getSsl().getKeyStore());
		assertEquals("PKCS12", config.getSsl().getKeyStore().getTypeOrDefault());
		assertEquals("global-secret", config.getSsl().getKeyStore().getPassword());

		assertTrue(config.getSsl().getHosts().containsKey("https://api.partner-a.com:443"));
		HostSslProperties partner = config.getSsl().getHosts().get("https://api.partner-a.com:443");
		assertNotNull(partner);
		assertNotNull(partner.getKeyStore());
		assertEquals("partner-a", partner.getKeyStore().getKeyAlias());
		assertEquals("partner-secret", partner.getKeyStore().getPassword());
		assertFalse(partner.getKeyStore().getLocation().getDescription().isBlank());

		assertTrue(config.getSsl().getHosts().containsKey("https://sandbox.partner-b.com:443"));
		HostSslProperties sandbox = config.getSsl().getHosts().get("https://sandbox.partner-b.com:443");
		assertNotNull(sandbox);
		assertTrue(sandbox.getTrustAll());
		assertTrue(sandbox.getInsecureHostnameVerification());

		KeyStoreProperties globalKeyStore = config.getSsl().getKeyStore();
		assertFalse(globalKeyStore.toString().contains("global-secret"));
		assertFalse(globalKeyStore.toString().contains("global-key-secret"));
		assertTrue(globalKeyStore.toString().contains("***"));
		KeyStoreProperties partnerKeyStore = partner.getKeyStore();
		assertFalse(partnerKeyStore.toString().contains("partner-secret"));
		assertFalse(config.getSsl().toString().contains("partner-secret"));
	}

	@Test
	void shouldKeepSslHostsEmptyByDefault() {
		MockEnvironment environment = new MockEnvironment();
		HttpClient5Config config = Binder.get(environment)
				.bind("spring.httpclient5", HttpClient5Config.class)
				.orElseGet(HttpClient5Config::new);
		config.setEnv(environment);

		assertNotNull(config.getSsl());
		assertTrue(config.getSsl().getHosts().isEmpty());
		assertFalse(config.getSsl().isTrustAll());
		assertFalse(config.getSsl().isInsecureHostnameVerification());
	}
}
