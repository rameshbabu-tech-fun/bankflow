package io.github.rameshbabu.bankflow.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.transfer.transfer.Transfer;
import io.github.rameshbabu.bankflow.transfer.transfer.TransferRepository;
import io.github.rameshbabu.bankflow.transfer.transfer.TransferStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class TransferApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransferRepository transfers;

    @Test
    void startsAndReportsHealthy() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void identifiesItselfOnTheInfoEndpoint() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("transfer-service"));
    }

    @Test
    void runsFlywayMigrationsAndLoadsLocalDemoData() {
        assertThat(transfers.findAll())
                .extracting(Transfer::getStatus)
                .containsExactlyInAnyOrder(TransferStatus.POSTED, TransferStatus.REJECTED, TransferStatus.PENDING);
    }
}
