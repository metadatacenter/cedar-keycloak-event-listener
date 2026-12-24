package org.metadatacenter.keycloak.provider.events;

import org.jspecify.annotations.Nullable;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.HttpStatus;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.apache.http.entity.ContentType;
import org.apache.http.util.EntityUtils;
import org.keycloak.connections.httpclient.HttpClientProvider;
import org.keycloak.models.KeycloakSession;
import org.metadatacenter.local.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.metadatacenter.local.HttpConstants.HTTP_AUTH_HEADER_APIKEY_PREFIX;
import static org.metadatacenter.local.HttpConstants.HTTP_HEADER_AUTHORIZATION;

public final class HttpCallExecutor {

  private static final Logger log = LoggerFactory.getLogger(HttpCallExecutor.class);

  /** The longest part of a refusal's body that a result keeps, so a large error page cannot flood the log. */
  static final int MAX_REFUSAL_LENGTH = 2000;

  /**
   * The status CEDAR answered with and, when it refused the call, the start of the body it sent. CEDAR
   * states the reason for a refusal in that body, such as an API key it could not verify, so the
   * caller can log why the call failed and not only that it did.
   */
  public static final class Result {

    private final int status;
    private final String refusal;

    Result(int status, String refusal) {
      this.status = status;
      this.refusal = refusal;
    }

    public int status() {
      return status;
    }

    public String refusal() {
      return refusal;
    }

    public boolean succeeded() {
      return status >= 200 && status < 300;
    }
  }

  private HttpCallExecutor() {}

  public static Result post(KeycloakSession session,
                            String url,
                            @Nullable String apiKey,
                            Map<String, Object> payload) {

    try {
      String body = JsonMapper.MAPPER.writeValueAsString(payload);

      HttpPost post = new HttpPost(url);
      post.setHeader(HTTP_HEADER_AUTHORIZATION,
          HTTP_AUTH_HEADER_APIKEY_PREFIX + apiKey);
      post.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));

      HttpClientProvider provider =
          session.getProvider(HttpClientProvider.class);

      HttpResponse response = provider.getHttpClient().execute(post);
      int status = response.getStatusLine().getStatusCode();
      Result result = new Result(status, "");
      if (!result.succeeded()) {
        result = new Result(status, refusal(response.getEntity(), apiKey));
      }
      EntityUtils.consumeQuietly(response.getEntity());
      return result;

    } catch (Exception e) {
      log.error("CEDAR callback request failed before receiving a response: url={}", url, e);
      return new Result(HttpStatus.SC_INTERNAL_SERVER_ERROR, "");
    }
  }

  private static String refusal(@Nullable HttpEntity entity, @Nullable String apiKey) {
    if (entity == null) {
      return "";
    }
    try (InputStream content = entity.getContent()) {
      if (content == null) {
        return "";
      }
      Reader reader = new InputStreamReader(content, StandardCharsets.UTF_8);
      char[] buf = new char[MAX_REFUSAL_LENGTH + 1];
      int total = 0;
      while (total < buf.length) {
        int n = reader.read(buf, total, buf.length - total);
        if (n < 0) {
          break;
        }
        total += n;
      }
      boolean truncated = total > MAX_REFUSAL_LENGTH;
      String text = new String(buf, 0, Math.min(total, MAX_REFUSAL_LENGTH));
      if (apiKey != null && !apiKey.isEmpty()) {
        text = text.replace(apiKey, "<redacted>");
      }
      return truncated ? text + "…" : text;
    } catch (IOException e) {
      return "(the body could not be read: " + e.getMessage() + ")";
    }
  }
}
