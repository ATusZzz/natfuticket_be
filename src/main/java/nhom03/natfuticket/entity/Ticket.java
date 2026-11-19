package nhom03.natfuticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import nhom03.natfuticket.enums.TicketStatusEnum;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ticket_id")
    private Long ticketId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_detail_id", nullable = false)
    private BookingDetail bookingDetail;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_type_id", nullable = false)
    private TicketType ticketType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id", nullable = false)
    private Show show;

    @Column(name = "ticket_code", nullable = false, unique = true, length = 64)
    private String ticketCode;

    @Column(name = "issued_index")
    private Integer issuedIndex;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private TicketStatusEnum status = TicketStatusEnum.VALID;

    @Column(name = "holder_name", nullable = false, length = 150)
    private String holderName;

    @Column(name = "holder_email", nullable = false, length = 254)
    private String holderEmail;

    @Column(name = "holder_phone", nullable = false, length = 20)
    private String holderPhone;

    @Column(name = "qr_code_url", nullable = true, length = 1024)
    private String qrCodeUrl;

    @Column(name = "qr_token_hash", nullable = false, unique = true, length = 64)
    private String qrTokenHash;

    @Column(name = "is_checked_in", nullable = false)
    private Boolean isCheckedIn = false;

    @Column(name = "check_in_time", nullable = true)
    private Instant checkInTime;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
