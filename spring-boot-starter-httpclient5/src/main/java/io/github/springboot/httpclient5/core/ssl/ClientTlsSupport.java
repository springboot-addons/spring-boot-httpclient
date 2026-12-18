package io.github.springboot.httpclient5.core.ssl;

import java.io.IOException;
import java.io.InputStream;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.SSLContext;

import org.apache.commons.lang3.StringUtils;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.ssl.HostnameVerificationPolicy;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.TrustAllStrategy;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.apache.hc.core5.ssl.SSLContexts;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import io.github.springboot.httpclient5.core.config.HttpClient5Config;
import io.github.springboot.httpclient5.core.config.model.HostSslProperties;
import io.github.springboot.httpclient5.core.config.model.KeyStoreProperties;
import io.github.springboot.httpclient5.core.config.model.SslProperties;
import lombok.extern.slf4j.Slf4j;

/**
 * Builds the TLS strategy from {@code spring.httpclient5.ssl.*} properties.
 * <p>
 * Keystores and SSL contexts are loaded eagerly so that invalid configurations
 * fail at startup instead of silently falling back to the system SSL context.
 */
@Component
@Slf4j
public class ClientTlsSupport {

	private final DefaultClientTlsStrategy defaultStrategy;
	private final Map<String, DefaultClientTlsStrategy> hostStrategies = new HashMap<>();
	private final ConfigurableClientTlsStrategy tlsStrategy;
	private final boolean configured;

	public ClientTlsSupport(HttpClient5Config config) {
		SslProperties ssl = config.getSsl();
		this.configured = isSslConfigured(ssl);

		KeyStoreProperties globalKeyStore = resolveKeyStore(ssl.getKeyStore(),
				"spring.httpclient5.ssl.key-store");
		if (ssl.isTrustAll()) {
			log.warn("SSL trust-all is enabled globally (spring.httpclient5.ssl.trust-all=true): "
					+ "server certificates are not verified");
		}
		if (ssl.isInsecureHostnameVerification()) {
			log.warn("SSL hostname verification is disabled globally "
					+ "(spring.httpclient5.ssl.insecure-hostname-verification=true)");
		}
		this.defaultStrategy = createStrategy("default", globalKeyStore, ssl.isTrustAll(),
				ssl.isInsecureHostnameVerification());

		for (Map.Entry<String, HostSslProperties> entry : ssl.getHosts().entrySet()) {
			String hostKey = entry.getKey();
			HostSslProperties hostProperties = entry.getValue();

			boolean trustAll = hostProperties.getTrustAll() != null ? hostProperties.getTrustAll() : ssl.isTrustAll();
			boolean insecureHostnameVerification = hostProperties.getInsecureHostnameVerification() != null
					? hostProperties.getInsecureHostnameVerification()
					: ssl.isInsecureHostnameVerification();

			KeyStoreProperties hostKeyStore = resolveKeyStore(hostProperties.getKeyStore(),
					"spring.httpclient5.ssl.hosts." + hostKey + ".key-store");
			if (hostKeyStore == null) {
				hostKeyStore = globalKeyStore;
			}

			if (trustAll) {
				log.warn("SSL trust-all is enabled for host {}: server certificates are not verified", hostKey);
			}
			if (insecureHostnameVerification) {
				log.warn("SSL hostname verification is disabled for host {}", hostKey);
			}

			hostStrategies.put(hostKey, createStrategy(hostKey, hostKeyStore, trustAll, insecureHostnameVerification));
		}

		this.tlsStrategy = new ConfigurableClientTlsStrategy(defaultStrategy, hostStrategies);
	}

	public boolean isConfigured() {
		return configured;
	}

	public ConfigurableClientTlsStrategy getTlsStrategy() {
		return tlsStrategy;
	}

	private static boolean isSslConfigured(SslProperties ssl) {
		return ssl.isTrustAll() || ssl.isInsecureHostnameVerification() || ssl.getKeyStore() != null
				|| !ssl.getHosts().isEmpty();
	}

	private KeyStoreProperties resolveKeyStore(KeyStoreProperties properties, String propertyPath) {
		if (properties == null) {
			return null;
		}
		if (properties.getLocation() == null) {
			throw new IllegalStateException(propertyPath + ".location is required when a keystore is configured");
		}
		return properties;
	}

	private DefaultClientTlsStrategy createStrategy(String hostKey, KeyStoreProperties keyStoreProperties,
			boolean trustAll, boolean insecureHostnameVerification) {
		if (keyStoreProperties == null && !trustAll && !insecureHostnameVerification) {
			return DefaultClientTlsStrategy.createSystemDefault();
		}
		String resourceDescription = keyStoreProperties != null
				? keyStoreProperties.getLocation().getDescription()
				: null;
		try {
			SSLContextBuilder builder = SSLContexts.custom();
			if (trustAll) {
				builder.loadTrustMaterial(TrustAllStrategy.INSTANCE);
			}
			if (keyStoreProperties != null) {
				KeyStore keyStore = loadKeyStore(hostKey, keyStoreProperties);
				String alias = resolveKeyAlias(hostKey, keyStore, keyStoreProperties.getKeyAlias());
				builder.loadKeyMaterial(keyStore, keyStoreProperties.getKeyPasswordChars(),
						(aliases, sslParameters) -> aliases.containsKey(alias) ? alias : null);
			}
			SSLContext sslContext = builder.build();
			if (insecureHostnameVerification) {
				return new DefaultClientTlsStrategy(sslContext, HostnameVerificationPolicy.CLIENT,
						NoopHostnameVerifier.INSTANCE);
			}
			return new DefaultClientTlsStrategy(sslContext);
		} catch (IllegalStateException e) {
			throw e;
		} catch (KeyStoreException | CertificateException | IOException | NoSuchAlgorithmException
				| UnrecoverableKeyException | KeyManagementException e) {
			throw new IllegalStateException("Unable to initialize SSL/TLS configuration for " + hostKey
					+ (resourceDescription != null ? " from keystore " + resourceDescription : "") + ": "
					+ e.getMessage(), e);
		}
	}

	private KeyStore loadKeyStore(String hostKey, KeyStoreProperties properties)
			throws KeyStoreException, IOException, NoSuchAlgorithmException, CertificateException {
		Resource location = properties.getLocation();
		if (!location.exists()) {
			throw new IllegalStateException("Keystore configured for " + hostKey + " was not found: "
					+ location.getDescription());
		}
		KeyStore keyStore = KeyStore.getInstance(properties.getTypeOrDefault());
		try (InputStream inputStream = location.getInputStream()) {
			keyStore.load(inputStream, properties.getPasswordChars());
		}
		return keyStore;
	}

	private String resolveKeyAlias(String hostKey, KeyStore keyStore, String configuredAlias)
			throws KeyStoreException {
		List<String> keyAliases = new ArrayList<>();
		for (String alias : Collections.list(keyStore.aliases())) {
			if (keyStore.isKeyEntry(alias)) {
				keyAliases.add(alias);
			}
		}
		Collections.sort(keyAliases);

		if (keyAliases.isEmpty()) {
			throw new IllegalStateException("Keystore configured for " + hostKey + " does not contain any private key");
		}
		if (StringUtils.isNotBlank(configuredAlias)) {
			if (!keyAliases.contains(configuredAlias)) {
				throw new IllegalStateException("Key alias '" + configuredAlias + "' configured for " + hostKey
						+ " was not found in keystore; available key aliases: " + keyAliases);
			}
			return configuredAlias;
		}
		if (keyAliases.size() > 1) {
			throw new IllegalStateException("Keystore configured for " + hostKey + " contains several private keys "
					+ keyAliases + "; set key-alias to select one");
		}
		return keyAliases.get(0);
	}
}
