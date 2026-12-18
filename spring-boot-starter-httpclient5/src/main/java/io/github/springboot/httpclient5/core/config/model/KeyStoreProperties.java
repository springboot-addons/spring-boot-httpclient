package io.github.springboot.httpclient5.core.config.model;

import org.apache.commons.lang3.StringUtils;
import org.springframework.core.io.Resource;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KeyStoreProperties {

	public static final String DEFAULT_TYPE = "PKCS12";

	private Resource location;
	private String type = DEFAULT_TYPE;
	private String password;
	private String keyPassword;
	private String keyAlias;

	public String getTypeOrDefault() {
		return StringUtils.isBlank(type) ? DEFAULT_TYPE : type;
	}

	public char[] getPasswordChars() {
		return password != null ? password.toCharArray() : null;
	}

	public char[] getKeyPasswordChars() {
		String effectivePassword = keyPassword != null ? keyPassword : password;
		return effectivePassword != null ? effectivePassword.toCharArray() : new char[0];
	}

	@Override
	public String toString() {
		return "KeyStoreProperties{location=" + location + ", type='" + type + "', keyAlias='" + keyAlias
				+ "', password='***', keyPassword='***'}";
	}
}
