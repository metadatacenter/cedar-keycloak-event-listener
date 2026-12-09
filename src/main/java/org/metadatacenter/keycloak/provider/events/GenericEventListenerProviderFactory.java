package org.metadatacenter.keycloak.provider.events;

import org.jspecify.annotations.Nullable;
import org.keycloak.Config;
import org.keycloak.events.EventListenerProvider;
import org.keycloak.events.EventListenerProviderFactory;
import org.keycloak.events.EventType;
import org.keycloak.events.admin.ResourceType;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;

public class GenericEventListenerProviderFactory implements EventListenerProviderFactory {

  private static final Logger log = LoggerFactory.getLogger(GenericEventListenerProviderFactory.class);
  // Set by init, which Keycloak calls before create. The API key is absent when the environment lacks it.
  private @Nullable Set<EventType> userEventList;
  private @Nullable String userEventCallbackURL;
  private @Nullable Set<ResourceType> adminResourceList;
  private @Nullable String adminResourceCallbackURL;
  private @Nullable String linkedDataUserBase;
  private @Nullable String apiKey;
  private @Nullable String clientId;

  @Override
  public EventListenerProvider create(KeycloakSession session) {
    Set<EventType> userEventList = this.userEventList;
    String userEventCallbackURL = this.userEventCallbackURL;
    Set<ResourceType> adminResourceList = this.adminResourceList;
    String adminResourceCallbackURL = this.adminResourceCallbackURL;
    String linkedDataUserBase = this.linkedDataUserBase;
    String clientId = this.clientId;
    if (userEventList == null || userEventCallbackURL == null || adminResourceList == null
        || adminResourceCallbackURL == null || linkedDataUserBase == null || clientId == null) {
      throw new IllegalStateException("The CEDAR event listener is configured in init, which Keycloak calls first");
    }
    return new GenericEventListenerProvider(session, userEventList, userEventCallbackURL, adminResourceList,
        adminResourceCallbackURL, linkedDataUserBase, apiKey, clientId);
  }

  @Override
  public void init(Config.Scope config) {
    String resourceServerHost = environment("CEDAR_RESOURCE_SERVER_HOST");
    String resourceServerPort = environment("CEDAR_RESOURCE_HTTP_PORT");
    if (resourceServerHost == null || resourceServerPort == null) {
      log.error("CEDAR_RESOURCE_SERVER_HOST and CEDAR_RESOURCE_HTTP_PORT must both be set, or no login reaches CEDAR");
    }
    String resourceServerURL = "http://" + resourceServerHost + ":" + resourceServerPort;

    userEventList = new HashSet<>();
    userEventList.add(EventType.LOGIN);

    userEventCallbackURL = resourceServerURL + "/command/auth-user-callback";

    adminResourceList = new HashSet<>();
    adminResourceList.add(ResourceType.USER);

    adminResourceCallbackURL = resourceServerURL + "/command/auth-admin-callback";

    linkedDataUserBase = "https://metadatacenter.org/users/";

    apiKey = environment("CEDAR_ADMIN_USER_API_KEY");
    clientId = "cedar-angular-app";

    log.info("***********************************************************************************************");
    log.info("************************** GenericEventListenerProviderFactory.init() *************************");
    log.info("adminResourceCallbackURL:" + adminResourceCallbackURL);
    log.info("adminResourceList       :" + adminResourceList);
    log.info("apiKey                  :" + (apiKey != null && !apiKey.isEmpty() ? "found" :
        "not found"));
    log.info("clientId                :" + clientId);
    log.info("linkedDataUserBase      :" + linkedDataUserBase);
    log.info("userEventCallbackURL    :" + userEventCallbackURL);
    log.info("userEventList           :" + userEventList);
    log.info("***********************************************************************************************");
  }

  /** The value of an environment variable of the Keycloak process. */
  protected @Nullable String environment(String name) {
    return System.getenv(name);
  }

  @Override
  public void postInit(KeycloakSessionFactory factory) {
  }

  @Override
  public void close() {
  }

  @Override
  public String getId() {
    return "CEDAR-event-listener";
  }

}
