package io.github.rameshbabu.bankflow.gateway;

import java.nio.file.Path;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/** Starts a real Keycloak with the demo users from {@code keycloak/bankflow-realm.json}. */
@TestConfiguration(proxyBeanMethods = false)
public class KeycloakContainer {

    @Bean
    GenericContainer<?> keycloak() {
        return new GenericContainer<>("keycloak/keycloak:26.8.4")
                .withCommand("start-dev", "--import-realm")
                .withCopyFileToContainer(
                        MountableFile.forHostPath(Path.of("../keycloak/bankflow-realm.json")),
                        "/opt/keycloak/data/import/bankflow-realm.json")
                .withExposedPorts(8080)
                .waitingFor(Wait.forHttp("/realms/bankflow").forPort(8080));
    }

    @Bean
    DynamicPropertyRegistrar issuer(GenericContainer<?> keycloak) {
        return properties ->
                properties.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuerOf(keycloak));
    }

    private static String issuerOf(GenericContainer<?> keycloak) {
        return "http://%s:%d/realms/bankflow".formatted(keycloak.getHost(), keycloak.getMappedPort(8080));
    }

    /** Signs a demo user in, whose password is the user name. */
    static String tokenOf(GenericContainer<?> keycloak, String user, String client) {
        return token(keycloak, Map.of(
                "grant_type", "password", "client_id", client, "username", user, "password", user));
    }

    /** Signs the transfer-service in, as itself. */
    static String tokenOfTransferService(GenericContainer<?> keycloak) {
        return token(keycloak, Map.of(
                "grant_type", "client_credentials",
                "client_id", "transfer-service",
                "client_secret", "local-demo-secret"));
    }

    private static String token(GenericContainer<?> keycloak, Map<String, String> parameters) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        parameters.forEach(form::add);
        return (String) RestClient.create()
                .post()
                .uri(issuerOf(keycloak) + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class)
                .get("access_token");
    }

    /** GitHub Actions sets {@code CI=true}. There the tests always run, so they can never be skipped unnoticed. */
    static boolean canRun() {
        return "true".equals(System.getenv("CI")) || DockerClientFactory.instance().isDockerAvailable();
    }
}
