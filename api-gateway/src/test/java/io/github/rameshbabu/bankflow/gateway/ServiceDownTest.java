package io.github.rameshbabu.bankflow.gateway;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** Nothing listens on port 1, like a service that is not started. */
@SpringBootTest(properties = "bankflow.services.accounts=http://localhost:1")
@AutoConfigureMockMvc
class ServiceDownTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aServiceThatIsDownIsA503() throws Exception {
        mockMvc.perform(get("/api/v1/accounts")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:service-unavailable"))
                .andExpect(jsonPath("$.instance").value("/api/v1/accounts"));
    }
}
