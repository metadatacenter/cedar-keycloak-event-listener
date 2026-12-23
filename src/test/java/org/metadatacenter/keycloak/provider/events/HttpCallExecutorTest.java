package org.metadatacenter.keycloak.provider.events;

import org.apache.http.HttpEntity;
import org.apache.http.StatusLine;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.connections.httpclient.HttpClientProvider;
import org.keycloak.models.KeycloakSession;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HttpCallExecutorTest {

  private static final String URL = "http://user:9005/command/auth-user-callback";

  private KeycloakSession session;
  private CloseableHttpClient httpClient;
  private CloseableHttpResponse response;
  private StatusLine statusLine;

  @BeforeEach
  void setUp() throws Exception {
    session = mock(KeycloakSession.class);
    HttpClientProvider provider = mock(HttpClientProvider.class);
    httpClient = mock(CloseableHttpClient.class);
    response = mock(CloseableHttpResponse.class);
    statusLine = mock(StatusLine.class);
    when(session.getProvider(HttpClientProvider.class)).thenReturn(provider);
    when(provider.getHttpClient()).thenReturn(httpClient);
    when(httpClient.execute(any(HttpUriRequest.class))).thenReturn(response);
    when(response.getStatusLine()).thenReturn(statusLine);
  }

  private void answer(int status, String body) {
    when(statusLine.getStatusCode()).thenReturn(status);
    when(response.getEntity()).thenReturn(new StringEntity(body, ContentType.APPLICATION_JSON));
  }

  private HttpCallExecutor.Result post() {
    return HttpCallExecutor.post(session, URL, "api-key", Map.of("event", "LOGIN"));
  }

  /** A refusal keeps the reason CEDAR gave, so the listener can log why the callback failed. */
  @Test
  void aRefusedCallKeepsTheReasonCedarGave() {
    String reason = "{\"errorKey\":\"apiKeyNotFound\",\"message\":\"The API key was not found.\"}";
    answer(401, reason);

    HttpCallExecutor.Result result = post();

    assertEquals(401, result.status());
    assertFalse(result.succeeded());
    assertEquals(reason, result.refusal());
  }

  @Test
  void anAcceptedCallKeepsNoBody() {
    answer(201, "{\"id\":\"https://metadatacenter.org/users/user-id\"}");

    HttpCallExecutor.Result result = post();

    assertTrue(result.succeeded());
    assertEquals("", result.refusal());
  }

  @Test
  void aLongRefusalIsCut() {
    answer(500, "x".repeat(HttpCallExecutor.MAX_REFUSAL_LENGTH + 500));

    String refusal = post().refusal();

    assertEquals(HttpCallExecutor.MAX_REFUSAL_LENGTH + 1, refusal.length());
    assertTrue(refusal.endsWith("…"));
  }

  @Test
  void aRefusalWithNoBodyKeepsNone() {
    when(statusLine.getStatusCode()).thenReturn(403);
    when(response.getEntity()).thenReturn(null);

    HttpCallExecutor.Result result = post();

    assertEquals(403, result.status());
    assertEquals("", result.refusal());
  }

  @Test
  void aCallThatGetsNoResponseCountsAsAServerError() throws Exception {
    when(httpClient.execute(any(HttpUriRequest.class))).thenThrow(new IOException("connection refused"));

    HttpCallExecutor.Result result = post();

    assertEquals(500, result.status());
    assertFalse(result.succeeded());
    assertEquals("", result.refusal());
  }

  @Test
  void aRefusalWithAnUnreadableBodyReportsTheReadFailure() throws Exception {
    HttpEntity entity = mock(HttpEntity.class);
    when(entity.getContent()).thenThrow(new IOException("stream reset"));
    when(statusLine.getStatusCode()).thenReturn(502);
    when(response.getEntity()).thenReturn(entity);

    HttpCallExecutor.Result result = post();

    assertEquals(502, result.status());
    assertFalse(result.succeeded());
    assertTrue(result.refusal().startsWith("(the body could not be read: "), result.refusal());
  }

  @Test
  void refusalRedactsApiKeyAndReadsBoundedStream() throws Exception {
    HttpEntity entity = mock(HttpEntity.class);
    java.util.concurrent.atomic.AtomicInteger bytesRead = new java.util.concurrent.atomic.AtomicInteger();
    when(entity.getContent()).thenReturn(new java.io.InputStream() {
      private final byte[] prefix = "echoed api-key-secret ".getBytes(java.nio.charset.StandardCharsets.UTF_8);
      @Override
      public int read() {
        int i = bytesRead.getAndIncrement();
        return i < prefix.length ? (prefix[i] & 0xff) : 'A';
      }
    });
    when(statusLine.getStatusCode()).thenReturn(500);
    when(response.getEntity()).thenReturn(entity);

    HttpCallExecutor.Result result = HttpCallExecutor.post(session, URL, "api-key-secret", Map.of("event", "LOGIN"));

    assertEquals(500, result.status());
    assertFalse(result.refusal().contains("api-key-secret"), result.refusal());
    assertTrue(result.refusal().contains("<redacted>"), result.refusal());
    assertTrue(result.refusal().endsWith("…"));
    assertTrue(bytesRead.get() <= HttpCallExecutor.MAX_REFUSAL_LENGTH + 16384,
        "must stop reading bounded stream instead of exhausting heap: read=" + bytesRead.get());
  }
}
