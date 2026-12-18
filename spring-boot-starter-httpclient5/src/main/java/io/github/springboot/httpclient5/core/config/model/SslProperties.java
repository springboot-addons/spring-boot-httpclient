package io.github.springboot.httpclient5.core.config.model;

import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.context.properties.NestedConfigurationProperty;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString
public class SslProperties {

	@NestedConfigurationProperty
	private KeyStoreProperties keyStore;

	private boolean trustAll;

	private boolean insecureHostnameVerification;

	@NestedConfigurationProperty
	private Map<String, HostSslProperties> hosts = new HashMap<>();
}
