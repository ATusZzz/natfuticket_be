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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import nhom03.natfuticket.enums.EventStatusEnum;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long eventId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_id", nullable = false)
    private User organizer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "slug", nullable = false, unique = true, length = 180)
    private String slug;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "description_image_id", unique = true)
    private Image description;

    @Column(name = "thumbnail_url", nullable = true, length = 1024)
    private String thumbnailUrl;

    @Column(name = "start_date", nullable = true)
    private Instant startDate;

    @Column(name = "end_date", nullable = true)
    private Instant endDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private EventStatusEnum status = EventStatusEnum.DRAFT;

    @Column(name = "is_featured", nullable = false)
    private Boolean isFeatured = false;

    @Column(name = "payment_info_reminder_status", nullable = true, length = 20)
    private String paymentInfoReminderStatus;

    @Column(name = "payment_info_reminder_sent_at", nullable = true)
    private Instant paymentInfoReminderSentAt;

    @Column(name = "payment_info_reminder_attempts", nullable = false)
    private Integer paymentInfoReminderAttempts = 0;

    @Column(name = "payment_info_reminder_next_retry_at", nullable = true)
    private Instant paymentInfoReminderNextRetryAt;

    @Column(name = "payment_info_reminder_claimed_at", nullable = true)
    private Instant paymentInfoReminderClaimedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "event", fetch = FetchType.LAZY)
    private List<Show> shows = new ArrayList<>();

    @OneToMany(mappedBy = "event", fetch = FetchType.LAZY)
    private List<Image> images = new ArrayList<>();

    @OneToOne(mappedBy = "event", fetch = FetchType.LAZY)
    private EventPaymentInfo paymentInfo;

    @OneToOne(mappedBy = "event", fetch = FetchType.LAZY)
    private Payout payout;
}
