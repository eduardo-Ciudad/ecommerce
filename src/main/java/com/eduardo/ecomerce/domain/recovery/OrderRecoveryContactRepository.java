package com.eduardo.ecomerce.domain.recovery;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface OrderRecoveryContactRepository extends JpaRepository<OrderRecoveryContact, UUID> {

    List<OrderRecoveryContact> findByOrderIdInOrderByContactedAtDesc(Collection<UUID> orderIds);

    boolean existsByOrderIdAndChannelAndContactedAtAfter(UUID orderId, RecoveryChannel channel, OffsetDateTime after);
}
