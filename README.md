# cedar-keycloak-event-listener

[![CI](https://github.com/metadatacenter/cedar-keycloak-event-listener/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/metadatacenter/cedar-keycloak-event-listener/actions/workflows/ci.yml)

Event listener for Keycloak

When someone signs in, the listener asks the resource server to create their CEDAR user, if it
does not yet exist. It does so for sign-ins through CEDAR's web client, `cedar-angular-app`, and
through any other client whose `cedar.provision-users` attribute is `true`. The development realm
sets that attribute on `cedar-e2e`, the client its test scripts sign in through, so a password grant
there creates the user as a browser sign-in would. A production realm needs no such client.

The listener runs inside Keycloak and packages only its own classes. Its service registration
activates `cedar-parent`'s `keycloak-provider` profile, so provided dependencies follow the
Keycloak platform rather than the CEDAR microservice platform. Build plugins, JUnit and Mockito
remain shared with the other CEDAR projects.

After installing the current parent with `cedarcli build parent`, check the dependency boundary:

```bash
python3 scripts/check_keycloak_platform.py
```

CI runs this check after Maven verification. It compares the complete provided dependency graph
with a standalone project importing `keycloak-parent` at the configured Keycloak version. A
changed version, missing library or additional library fails the check. Reports are retained in
`target/keycloak-platform/`; `--settings <path>` uses the same Maven settings as the build.

## Development

Requires Java 21. From a configured CEDAR workspace, build with `cedarcli build java` or run
`./mvnw verify` directly. Setup, Keycloak baseline, and theme/listener deployment details are
maintained in the [CEDAR backend runbook](https://github.com/metadatacenter/cedar-development/blob/develop/ops/BACKEND-RUNBOOK.md).

## Questions

If you have questions about this repository, please subscribe to the [CEDAR Developer Support
mailing list](https://mailman.stanford.edu/mailman/listinfo/cedar-developers).
After subscribing, send messages to cedar-developers at lists.stanford.edu.
