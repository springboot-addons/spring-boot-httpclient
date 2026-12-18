package io.github.springboot.httpclient5.core.configure;

import org.apache.hc.client5.http.SchemePortResolver;
import org.apache.hc.client5.http.impl.DefaultSchemePortResolver;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.io.ManagedHttpClientConnection;
import org.apache.hc.client5.http.socket.LayeredConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.http.io.HttpConnectionFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.springboot.httpclient5.core.config.HttpClient5Config;
import io.github.springboot.httpclient5.core.config.model.ConnectionManagerConfigProperties;
import io.github.springboot.httpclient5.core.ssl.ClientTlsSupport;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;
import lombok.extern.slf4j.Slf4j;

@Configuration
@Slf4j
public class HttpClientConnectionManagerConfigurer {
	@Autowired
	private HttpClient5Config config;
	
	@Autowired
	private ObjectProvider<PoolingHttpClientConnectionManagerPostConfigurer> cmConfigurers;

	@Autowired
	private ClientTlsSupport clientTlsSupport;
	
	@Bean
	public PoolingHttpClientConnectionManager defaultConnectionManager(
			@Autowired(required = false) ObjectProvider<LayeredConnectionSocketFactory> sslSocketFactoryProvider,
			@Autowired(required = false) ObjectProvider<TlsSocketStrategy> tlsSocketStrategyProvider,
			@Autowired(required = false) ObjectProvider<HttpConnectionFactory<ManagedHttpClientConnection>> httpConnectionFactory,
			@Autowired(required = false) ObjectProvider<SchemePortResolver> schemePortResolverProvider
			) {
        // Create a connection manager with custom configuration.
		ConnectionManagerConfigProperties pool = config.getPool();
		httpConnectionFactory.ifAvailable(pool::setConnectionFactory);
		if (sslSocketFactoryProvider.getIfAvailable() != null) {
			sslSocketFactoryProvider.ifAvailable(pool::setSSLSocketFactory);
		} else if (tlsSocketStrategyProvider.getIfAvailable() != null) {
			tlsSocketStrategyProvider.ifAvailable(pool::setTlsSocketStrategy);
		} else if (clientTlsSupport.isConfigured()) {
			pool.setTlsSocketStrategy(clientTlsSupport.getTlsStrategy());
		}
		schemePortResolverProvider.ifAvailable(pool::setSchemePortResolver);
		pool.setDefaultSocketConfig(pool.getDefaultSocketConfig().build()) ;
		
		if (pool.getDefaultConnectionConfig() != null) {
			pool.setDefaultConnectionConfig(pool.getDefaultConnectionConfig().build()) ;
		}
		log.debug("Connection Manager is {}", pool);
		
		PoolingHttpClientConnectionManager connectionManager = pool.build();
		ConfigurableConnPoolControl wrapper = new PoolingHttpClientConnectionManagerWrapper(connectionManager) ;
		cmConfigurers.orderedStream().forEach(c -> c.configure(wrapper, false));
		
		return connectionManager ;
	}
	
	@Bean
	@ConditionalOnMissingBean
	public SchemePortResolver schemePortResolver() {
		return new DefaultSchemePortResolver();
	}
	
	@RequiredArgsConstructor
	public static class PoolingHttpClientConnectionManagerWrapper implements ConfigurableConnPoolControl {
		@Delegate
		private final PoolingHttpClientConnectionManager internal ;
	}
}
