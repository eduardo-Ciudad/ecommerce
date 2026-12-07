package com.eduardo.ecomerce.domain.recovery;

import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.user.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "order_recovery_contacts")
@Getter
@Setter
@NoArgsConstructor
public class OrderRecoveryContact {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RecoveryChannel channel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contacted_by")
    private User contactedBy;

    @Column(length = 500)
    private String note;

    @Column(name = "contacted_at", nullable = false)
    private OffsetDateTime contactedAt;
}
