package nhom03.natfuticket.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "system_settings")
@Getter
@Setter
@NoArgsConstructor
public class SystemSettings {
    @Id
    @Column(name = "settings_id")
    private Long id;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "ticket_hold_minutes", nullable = false)
    private Integer ticketHoldMinutes;

    @Column(name = "max_tickets_per_order", nullable = false)
    private Integer maxTicketsPerOrder;

    @Column(name = "platform_fee_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal platformFeePercent;

    @Column(name = "enable_refunds", nullable = false)
    private Boolean enableRefunds;

    @Column(name = "refund_deadline_hours", nullable = false)
    private Integer refundDeadlineHours;

    @Column(name = "platform_name", nullable = false, length = 150)
    private String platformName;

    @Column(name = "support_email", nullable = false, length = 254)
    private String supportEmail;

    @Column(name = "support_phone", nullable = false, length = 20)
    private String supportPhone;

    @Column(name = "maintenance_mode", nullable = false)
    private Boolean maintenanceMode;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
