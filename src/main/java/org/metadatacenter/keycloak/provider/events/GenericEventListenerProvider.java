package org.metadatacenter.keycloak.provider.events;

import org.jspecify.annotations.Nullable;
import org.keycloak.events.Event;
import org.keycloak.events.EventListenerProvider;
import org.keycloak.events.EventType;
import org.keycloak.events.admin.AdminEvent;
import org.keycloak.models.ClientModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.metadatacenter.local.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class GenericEventListenerProvider implements EventListenerProvider {

  private static final Logger log = LoggerFactory.getLogger(GenericEventListenerProvider.class);

  protected static final String EVENT = "event";
  protected static final String EVENT_USER = "eventUser";
  /** The client attribute that makes logins through a client other than the web client create CEDAR users. */
  static final String PROVISIONING_ATTRIBUTE = "cedar.provision-users";
  private final KeycloakSession session;
  private final Set<EventType> userEventList;
  private final String userEventCallbackURL;
  private final String linkedDataUserBase;
  private final @Nullable String apiKey;
  private final String clientId;

  public GenericEventListenerProvider(KeycloakSession session, Set<EventType> userEventList, String
      userEventCallbackURL,
                                      String linkedDataUserBase, @Nullable String apiKey, String clientId) {
    this.session = session;
    this.userEventList = userEventList;
    this.userEventCallbackURL = userEventCallbackURL;
    this.linkedDataUserBase = linkedDataUserBase;
    this.apiKey = apiKey;
    this.clientId = clientId;
  }

  @Override
  public void onEvent(@Nullable Event event) {
    if (event == null) {
      return;
    }
    log.info("KeycloakUserEvent:" + event.getType() + ":" + event.getClientId());
    if (!userEventList.contains(event.getType())) {
      return;
    }
    RealmModel realm = session.realms().getRealm(event.getRealmId());
    if (provisionsUsers(realm, event.getClientId())) {
      if (realm == null || event.getUserId() == null) {
        log.warn("Skipping CEDAR user provisioning callback: missing realm or userId for eventType={}", event.getType());
        return;
      }
      log.info("keycloak event matches conditions:" + userEventCallbackURL);
      UserModel user = session.users().getUserById(realm, event.getUserId());
      if (user == null) {
        log.warn("Skipping CEDAR user provisioning callback: user not found for userId={}", event.getUserId());
        return;
      }
      performCall(userEventCallbackURL, apiKey, event, user);
    }
  }

  /**
   * Whether a login through this client creates the CEDAR user. CEDAR's web client always does. Any
   * other client does only when the realm marks it with {@link #PROVISIONING_ATTRIBUTE}, as a
   * development realm marks the client its test scripts sign in through.
   */
  private boolean provisionsUsers(RealmModel realm, String eventClientId) {
    if (clientId.equals(eventClientId)) {
      return true;
    }
    if (realm == null || eventClientId == null) {
      return false;
    }
    ClientModel client = realm.getClientByClientId(eventClientId);
    return client != null && "true".equals(client.getAttribute(PROVISIONING_ATTRIBUTE));
  }

  @Override
  public void onEvent(AdminEvent event, boolean includeRepresentation) {
    // Only user logins provision CEDAR accounts. Admin events have no callback.
  }

  private void performCall(String url, @Nullable String apiKey, Event event, UserModel user) {
    Map<String, Object> map = new HashMap<>();
    map.put(EVENT, JsonMapper.MAPPER.valueToTree(event));
    map.put(EVENT_USER, userToMap(user));
    HttpCallExecutor.Result result = HttpCallExecutor.post(session, url, apiKey, map);
    if (!result.succeeded()) {
      log.error("CEDAR user provisioning callback failed: status={}, url={}, eventType={}, userId={}, response={}",
          result.status(), url, event.getType(), event.getUserId(), result.refusal());
    }
  }

  private Map<String, Object> userToMap(UserModel user) {
    Map<String, Object> m = new HashMap<>();
    m.put("@id", linkedDataUserBase + user.getId());
    m.put("firstName", user.getFirstName());
    m.put("lastName", user.getLastName());
    m.put("email", user.getEmail());
    return m;
  }

  @Override
  public void close() {
  }

}
