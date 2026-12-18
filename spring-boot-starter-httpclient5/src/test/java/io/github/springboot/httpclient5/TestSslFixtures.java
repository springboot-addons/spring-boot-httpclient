package io.github.springboot.httpclient5;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates test-only SSL keystores with the JDK keytool to avoid committing
 * binary fixture files.
 */
public final class TestSslFixtures {

	public static final String PASSWORD = "changeit";
	public static final String CLIENT_ALIAS = "test-client";

	private final Path clientKeystore;
	private final Path multiKeyKeystore;
	private final Path clientJksKeystore;
	private final Path serverKeystore;
	private final Path serverTruststore;
	private final Path mismatchedServerKeystore;

	private TestSslFixtures(Path directory) {
		this.clientKeystore = directory.resolve("client.p12");
		this.multiKeyKeystore = directory.resolve("multi.p12");
		this.clientJksKeystore = directory.resolve("client.jks");
		this.serverKeystore = directory.resolve("server.p12");
		this.serverTruststore = directory.resolve("server-trust.p12");
		this.mismatchedServerKeystore = directory.resolve("server-mismatched.p12");
	}

	public static TestSslFixtures create(Path directory) {
		try {
			Files.createDirectories(directory);
			TestSslFixtures fixtures = new TestSslFixtures(directory);
			fixtures.generateClientKeystores(directory);
			fixtures.generateServerKeystores(directory);
			return fixtures;
		} catch (IOException | InterruptedException e) {
			if (e instanceof InterruptedException) {
				Thread.currentThread().interrupt();
			}
			throw new IllegalStateException("Unable to generate SSL test fixtures", e);
		}
	}

	private void generateClientKeystores(Path directory) throws IOException, InterruptedException {
		Path keytool = keytool();
		List<String> generateClient = new ArrayList<>();
		generateClient.addAll(List.of(keytool.toString(), "-genkeypair", "-alias", CLIENT_ALIAS,
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=" + CLIENT_ALIAS,
				"-storetype", "PKCS12", "-keystore", clientKeystore.toString(),
				"-storepass", PASSWORD, "-keypass", PASSWORD, "-noprompt"));
		run(generateClient);

		run(List.of(keytool.toString(), "-genkeypair", "-alias", "key-a",
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=key-a",
				"-storetype", "PKCS12", "-keystore", multiKeyKeystore.toString(),
				"-storepass", PASSWORD, "-keypass", PASSWORD, "-noprompt"));
		run(List.of(keytool.toString(), "-genkeypair", "-alias", "key-b",
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=key-b",
				"-storetype", "PKCS12", "-keystore", multiKeyKeystore.toString(),
				"-storepass", PASSWORD, "-keypass", PASSWORD, "-noprompt"));

		run(List.of(keytool.toString(), "-importkeystore",
				"-srckeystore", clientKeystore.toString(), "-srcstoretype", "PKCS12",
				"-srcstorepass", PASSWORD, "-destkeystore", clientJksKeystore.toString(),
				"-deststoretype", "JKS", "-deststorepass", PASSWORD, "-noprompt"));

		// Export the client certificate and trust it in the test server truststore.
		Path clientCertificate = directory.resolve("client.cer");
		run(List.of(keytool.toString(), "-exportcert", "-alias", CLIENT_ALIAS,
				"-keystore", clientKeystore.toString(), "-storepass", PASSWORD,
				"-file", clientCertificate.toString()));
		run(List.of(keytool.toString(), "-importcert", "-alias", CLIENT_ALIAS, "-noprompt",
				"-file", clientCertificate.toString(), "-keystore", serverTruststore.toString(),
				"-storetype", "PKCS12", "-storepass", PASSWORD));
	}

	private void generateServerKeystores(Path directory) throws IOException, InterruptedException {
		Path keytool = keytool();
		run(List.of(keytool.toString(), "-genkeypair", "-alias", "server",
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=localhost",
				"-ext", "san=dns:localhost,ip:127.0.0.1",
				"-storetype", "PKCS12", "-keystore", serverKeystore.toString(),
				"-storepass", PASSWORD, "-keypass", PASSWORD, "-noprompt"));
		run(List.of(keytool.toString(), "-genkeypair", "-alias", "server",
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=other.example.com",
				"-storetype", "PKCS12", "-keystore", mismatchedServerKeystore.toString(),
				"-storepass", PASSWORD, "-keypass", PASSWORD, "-noprompt"));
	}

	private static Path keytool() {
		boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
		return Path.of(System.getProperty("java.home"), "bin", windows ? "keytool.exe" : "keytool");
	}

	private static void run(List<String> command) throws IOException, InterruptedException {
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		int exitCode = process.waitFor();
		if (exitCode != 0) {
			throw new IllegalStateException("keytool command failed (" + exitCode + "): " + output);
		}
	}

	public Path clientKeystore() {
		return clientKeystore;
	}

	public Path multiKeyKeystore() {
		return multiKeyKeystore;
	}

	public Path clientJksKeystore() {
		return clientJksKeystore;
	}

	public Path serverKeystore() {
		return serverKeystore;
	}

	public Path serverTruststore() {
		return serverTruststore;
	}

	public Path mismatchedServerKeystore() {
		return mismatchedServerKeystore;
	}
}
