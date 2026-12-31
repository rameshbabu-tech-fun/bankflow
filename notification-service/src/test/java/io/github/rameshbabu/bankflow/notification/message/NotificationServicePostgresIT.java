package io.github.rameshbabu.bankflow.notification.message;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rameshbabu.bankflow.notification.PostgresTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;

/** The same tests on a real PostgreSQL, whose unique constraint is the one that counts. */
@PostgresTest
@ActiveProfiles("postgres")
@ExtendWith(OutputCaptureExtension.class)
class NotificationServicePostgresIT extends NotificationServiceTest {

    /** By default PostgreSQL's error quotes the row that already exists. */
    @Test
    void aClashDoesNotPutTheAccountNumberIntoTheLog(CapturedOutput log) throws Exception {
        twoInstancesAtOnceSendTheMessageOnce();

        assertThat(log).contains("uk_notification_event_account").doesNotContain(ADA);
    }
}
