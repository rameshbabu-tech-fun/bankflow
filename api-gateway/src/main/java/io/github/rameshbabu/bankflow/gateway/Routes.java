package io.github.rameshbabu.bankflow.gateway;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

/** Which service answers which address. The request is passed on as it is, with the caller's token. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RateLimits.class)
public class Routes {

    @Bean
    RouterFunction<ServerResponse> routesToServices(
            @Value("${bankflow.services.accounts}") String accounts,
            @Value("${bankflow.services.transfers}") String transfers,
            RateLimits limits) {
        RateLimiter allRequests = new RateLimiter(limits.allRequests());
        RateLimiter newTransfers = new RateLimiter(limits.newTransfers());

        return route("accounts")
                .route(path("/api/v1/accounts/**"), http())
                .before(uri(accounts))
                .filter(allRequests)
                .build()
                .and(route("transfers")
                        .route(path("/api/v1/transfers/**"), http())
                        .before(uri(transfers))
                        .filter(allRequests)
                        .filter((request, next) -> request.method() == HttpMethod.POST
                                ? newTransfers.filter(request, next)
                                : next.handle(request))
                        .build());
    }
}
