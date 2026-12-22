package io.github.springboot.httpclient5;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;

import io.github.springboot.httpclient5.actuator.adaptive.AdaptiveTimeoutEndpoint;

class AdaptiveTimeoutEndpointIdTest {

	@Test
	void endpointIdUsesSpringBootCompliantFormat() {
		Endpoint endpoint = AdaptiveTimeoutEndpoint.class.getAnnotation(Endpoint.class);
		assertNotNull(endpoint);
		String id = endpoint.id();
		assertTrue(id.matches("[a-z][a-z0-9]*"),
				() -> "Endpoint id must be lowercase alphanumeric without separators: " + id);
	}
}
