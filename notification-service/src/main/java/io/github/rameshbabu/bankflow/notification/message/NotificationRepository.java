package io.github.rameshbabu.bankflow.notification.message;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface NotificationRepository extends JpaRepository<Notification, UUID> {

    boolean existsByEventIdAndAccountNumber(UUID eventId, String accountNumber);
}
