package io.github.springboot.httpclient5.core.ssl;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLSocket;

import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.concurrent.FutureCallback;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.nio.ssl.TlsStrategy;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.apache.hc.core5.net.NamedEndpoint;
import org.apache.hc.core5.reactor.ssl.TransportSecurityLayer;
import org.apache.hc.core5.util.Timeout;

/**
 * TLS strategy delegating to a per-host {@link DefaultClientTlsStrategy}.
 * <p>
 * The target host is known by HttpClient 5 when upgrading a connection (it is not
 * read from the socket, so proxies are supported), which allows selecting the
 * client certificate and trust/hostname policy configured for that host.
 */
public class ConfigurableClientTlsStrategy implements TlsStrategy, TlsSocketStrategy {

	private final DefaultClientTlsStrategy defaultStrategy;
	private final Map<String, DefaultClientTlsStrategy> hostStrategies;

	public ConfigurableClientTlsStrategy(DefaultClientTlsStrategy defaultStrategy,
			Map<String, DefaultClientTlsStrategy> hostStrategies) {
		this.defaultStrategy = defaultStrategy;
		this.hostStrategies = Map.copyOf(hostStrategies);
	}

	@Override
	public SSLSocket upgrade(Socket socket, String hostname, int port, Object attachment, HttpContext context)
			throws IOException {
		return resolve(hostKey("https", hostname, port)).upgrade(socket, hostname, port, attachment, context);
	}

	@Override
	public boolean upgrade(TransportSecurityLayer tlsSession, HttpHost host, SocketAddress localAddress,
			SocketAddress remoteAddress, Object attachment, Timeout handshakeTimeout) {
		return resolve(resolveHostKey(host)).upgrade(tlsSession, host, localAddress, remoteAddress, attachment,
				handshakeTimeout);
	}

	@Override
	public void upgrade(TransportSecurityLayer tlsSession, NamedEndpoint endpoint, Object attachment,
			Timeout handshakeTimeout, FutureCallback<TransportSecurityLayer> callback) {
		String scheme = endpoint instanceof HttpHost ? ((HttpHost) endpoint).getSchemeName() : "https";
		resolve(hostKey(scheme, endpoint.getHostName(), endpoint.getPort())).upgrade(tlsSession, endpoint, attachment,
				handshakeTimeout, callback);
	}

	private DefaultClientTlsStrategy resolve(String hostKey) {
		return hostStrategies.getOrDefault(hostKey, defaultStrategy);
	}

	static String resolveHostKey(HttpHost host) {
		String scheme = host.getSchemeName() != null ? host.getSchemeName() : "https";
		return hostKey(scheme, host.getHostName(), host.getPort());
	}

	static String hostKey(String scheme, String hostname, int port) {
		String normalizedScheme = scheme != null ? scheme : "https";
		int normalizedPort = port > 0 ? port : ("https".equalsIgnoreCase(normalizedScheme) ? 443 : 80);
		try {
			return new HttpHost(normalizedScheme.toLowerCase(Locale.ROOT), hostname, normalizedPort).toURI();
		} catch (RuntimeException e) {
			return normalizedScheme.toLowerCase(Locale.ROOT) + "://" + hostname + ":" + normalizedPort;
		}
	}
}
