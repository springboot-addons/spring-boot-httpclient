package io.github.springboot.httpclient5;
import java.net.SocketTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.hc.client5.http.async.methods.SimpleHttpRequest;
import org.apache.hc.client5.http.async.methods.SimpleHttpResponse;
import org.apache.hc.client5.http.impl.async.CloseableHttpAsyncClient;
import org.apache.hc.core5.concurrent.FutureCallback;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import io.github.springboot.httpclient5.core.utils.LoggingFutureCallback;
import lombok.extern.slf4j.Slf4j;

/**
 * http client auto configuration tests
 *
 * @author sru
 */
@SpringBootTest(webEnvironment = WebEnvironment.NONE, 
		properties = { "spring.httpclient5.user-agent=HttpClient5Async/SRU",
			    "spring.httpclient5.request-config.default.retry-config.max-retries=0"})
@ActiveProfiles("test")
@Slf4j
@DirtiesContext
public class AsyncTests extends AbstractHttpBinTest {

	@Autowired
	CloseableHttpAsyncClient async;

	@Test
	public void testAsyncHttpClient() throws Exception {
		final SimpleHttpRequest httpGet = SimpleHttpRequest.create("GET", Constants.HTTPBIN_TEST_HOST + "/headers");
		Future<SimpleHttpResponse> future = async.execute(httpGet, LoggingFutureCallback.INSTANCE);
		
		SimpleHttpResponse response = future.get() ;
		Assertions.assertEquals(200, response.getCode()) ;
		Assertions.assertTrue(response.getBodyText().contains("HttpClient5Async/SRU")) ;
	}
	
	@Test
	public void testAsyncHttpClientTimeout() throws Exception {
		final SimpleHttpRequest httpGet = SimpleHttpRequest.create("GET", Constants.HTTPBIN_TEST_HOST + "/delay/4");
		CountDownLatch completion = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Future<SimpleHttpResponse> future = async.execute(httpGet, new FutureCallback<SimpleHttpResponse>() {

			@Override
			public void completed(SimpleHttpResponse result) {
				failure.set(new AssertionError("Should have timeout")) ;
				completion.countDown();
			}

			@Override
			public void failed(Exception ex) {
				failure.set(ex);
				completion.countDown();
			}

			@Override
			public void cancelled() {
				failure.set(new AssertionError("Should not have been cancel")) ;
				completion.countDown();
			}
		});
		Assertions.assertTrue(completion.await(10, TimeUnit.SECONDS),
				"Async request should complete within 10 seconds") ;
		Assertions.assertInstanceOf(SocketTimeoutException.class, failure.get(),
				"Async request should fail with a timeout, got: " + failure.get()) ;
		Assertions.assertFalse(future.isCancelled()) ;
		Assertions.assertTrue(future.isDone()) ;
		
	}	
}
