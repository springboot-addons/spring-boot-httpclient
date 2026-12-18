package io.github.springboot.httpclient5.core.config.model;

import org.springframework.boot.context.properties.NestedConfigurationProperty;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString
public class HostSslProperties {

	@NestedConfigurationProperty
	private KeyStoreProperties keyStore;

	private Boolean trustAll;

	private Boolean insecureHostnameVerification;
}
