package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntFunction;
import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.request.*;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.BookingExpirationService;
import nhom03.natfuticket.service.BookingService;
import nhom03.natfuticket.service.EmailService;
import nhom03.natfuticket.service.PaymentConfirmationService;
import nhom03.natfuticket.service.PaymentService;
import nhom03.natfuticket.service.RefundService;
import nhom03.natfuticket.service.TicketService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@EnabledIfSystemProperty(named = "natfu.test.database", matches = "true")
@SpringBootTest(
    properties = {
      "spring.config.import=",
      "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev_nwte",
      "spring.datasource.username=natfu_verify",
      "spring.datasource.password=",
      "spring.jpa.show-sql=false",
      "spring.data.redis.url=redis://127.0.0.1:1",
      "spring.mail.host=127.0.0.1",
      "spring.mail.port=1",
      "spring.mail.username=rollback@example.invalid",
      "spring.mail.password=test-only",
      "cloudinary.cloud-name=test-only",
      "cloudinary.api-key=test-only",
      "cloudinary.api-secret=test-only",
      "app.jwt.secret.access=rollback-test-only-access-key-at-least-32-bytes",
      "app.jwt.secret.refresh=rollback-test-only-refresh-key-at-least-32-bytes",
      "app.bookings.expiration-job-enabled=false",
      "SEPAY_API_BASE_URL=https://userapi-sandbox.sepay.vn/v2",
      "SEPAY_API_TOKEN=test-only",
      "SEPAY_WEBHOOK_SECRET=test-only",
      "SEPAY_BANK_ACCOUNT_ID=rollback-merchant-id",
      "SEPAY_ACCOUNT_NUMBER=rollback-merchant",
      "SEPAY_BANK_NAME=TestBank",
      "SEPAY_ACCOUNT_NAME=Rollback test",
      "SEPAY_PAYMENT_CODE_PREFIX=NATFU",
      "SEPAY_DEMO_BUYER_BANK_ACCOUNT_ID=test-only",
      "SEPAY_DEMO_BUYER_ACCOUNT_NUMBER=test-only",
      "FRONTEND_URL=http://127.0.0.1:5180",
      "TICKET_QR_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    })
@AutoConfigureMockMvc
abstract class PaymentDatabaseFixture {
  @Autowired protected PaymentConfirmationService confirmation;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired protected EntityManager entityManager;
  @MockitoSpyBean protected TicketServiceImpl tickets;
  @MockitoBean protected EmailService email;
  @MockitoBean protected RefundService refunds;
  @Autowired protected BookingService bookingService;
  @Autowired protected BookingExpirationService expiration;
  @Autowired protected TicketService ticketService;
  @Autowired protected PaymentService paymentService;
  @Autowired protected RefundRepository refundRepository;
  @Autowired protected MockMvc mvc;

  protected TicketServiceImpl ticketTarget;

  protected Long accountId, userId, eventId, showId, typeId, bookingId;
  protected String paymentCode, transactionId;
  protected final AtomicBoolean observedWrites = new AtomicBoolean();

  @BeforeEach
  void fixture() {

    assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    assertTrue(AopUtils.isAopProxy(confirmation));

    ticketTarget = AopTestUtils.getUltimateTargetObject(tickets);
    String suffix = UUID.randomUUID().toString().replace("-", "");
    transactionId = "rollback-" + suffix;
    paymentCode = "NATFU" + suffix;
    accountId =
        insert(
            """
            INSERT INTO accounts(email,password_hash,role,is_active,is_email_verified)
            VALUES (?,'test-only','CUSTOMER',true,true) RETURNING account_id
            """,
            suffix + "@example.invalid");
    userId =
        insert(
            "INSERT INTO users(account_id,full_name) VALUES (?,'Rollback test')"
                + " RETURNING user_id",
            accountId);
    eventId =
        insert(
            """
INSERT INTO events(organizer_id,category_id,title,slug,status,start_date,end_date)
SELECT organizer_id,category_id,'Rollback test',?,'PUBLISHED',
    clock_timestamp()+INTERVAL '1 hour',clock_timestamp()+INTERVAL '2 hours'
FROM events ORDER BY event_id LIMIT 1 RETURNING event_id
""",
            "rollback-" + suffix);
    showId =
        insert(
            """
INSERT INTO shows(event_id,venue_id,show_name,start_time,end_time,status)
VALUES (?,(SELECT min(venue_id) FROM venues),'Rollback show',
    clock_timestamp()+INTERVAL '1 hour',clock_timestamp()+INTERVAL '2 hours','SCHEDULED')
RETURNING show_id
""",
            eventId);
    typeId =
        insert(
            """
INSERT INTO ticket_types(show_id,name,price,total_quantity,sold_quantity,reserved_quantity,
    max_per_order,sale_start_at,sale_end_at)
VALUES (?,'Rollback ticket',100000,10,0,2,8,clock_timestamp()-INTERVAL '1 hour',
    clock_timestamp()+INTERVAL '30 minutes') RETURNING ticket_type_id
""",
            showId);
    bookingId =
        insert(
            """
INSERT INTO bookings(user_id,booking_code,payment_code,contact_name,contact_email,
    contact_phone,expires_at,status,subtotal,platform_fee_amount,total_amount)
VALUES (?, ?, ?, 'Rollback test','rollback@example.invalid','0901234567',
    clock_timestamp()+INTERVAL '15 minutes','PENDING',200000,10000,210000)
RETURNING booking_id
""",
            userId,
            "BK-" + suffix,
            paymentCode);
    jdbc.update(
        """
        INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal)
        VALUES (?,?,2,100000,200000)
        """,
        bookingId,
        typeId);
  }

  @AfterEach
  void cleanup() {

    if (bookingId != null) {
      jdbc.update(
          "DELETE FROM refunds WHERE receipt_id IN (SELECT receipt_id FROM payment_receipts WHERE"
              + " booking_id=?)",
          bookingId);
      jdbc.update(
          "DELETE FROM payment_receipts WHERE booking_id=? OR provider_transaction_id=?",
          bookingId,
          transactionId);
      jdbc.update(
          "DELETE FROM tickets WHERE booking_detail_id IN (SELECT booking_detail_id FROM"
              + " booking_details WHERE booking_id=?)",
          bookingId);
      jdbc.update("DELETE FROM payments WHERE booking_id=?", bookingId);
      jdbc.update("DELETE FROM booking_details WHERE booking_id=?", bookingId);
      jdbc.update("DELETE FROM bookings WHERE booking_id=?", bookingId);
    }
    if (showId != null) jdbc.update("DELETE FROM ticket_types WHERE show_id=?", showId);
    if (showId != null) jdbc.update("DELETE FROM shows WHERE show_id=?", showId);
    if (eventId != null) jdbc.update("DELETE FROM events WHERE event_id=?", eventId);
    if (userId != null) jdbc.update("DELETE FROM users WHERE user_id=?", userId);
    if (accountId != null) jdbc.update("DELETE FROM accounts WHERE account_id=?", accountId);
  }

  protected CustomerUserDetails actor(long id, RoleEnum role) {
    Account a = new Account();
    a.setAccountId(id);
    a.setRole(role);
    a.setEmail("test@example.invalid");
    a.setIsActive(true);
    a.setIsEmailVerified(true);
    return new CustomerUserDetails(a);
  }

  protected long insertRefund(long receiptId) {
    return insert(
        "INSERT INTO"
            + " refunds(receipt_id,business_key,idempotency_key,amount,reason,status,attempt_count,created_at)"
            + " SELECT receipt_id,?,?,amount,COALESCE(review_reason,'PAID_AFTER_EXPIRY'),"
            + " 'WAITING',0,clock_timestamp() FROM payment_receipts WHERE receipt_id=? RETURNING"
            + " refund_id",
        "refund-test-" + UUID.randomUUID(),
        "key-" + UUID.randomUUID(),
        receiptId);
  }

  protected long addSecondType(int total, int held) {
    long id =
        insert(
            "INSERT INTO"
                + " ticket_types(show_id,name,price,total_quantity,sold_quantity,reserved_quantity,max_per_order,sale_start_at,sale_end_at)"
                + " VALUES (?,'Second',100000,?,0,?,1,clock_timestamp()-INTERVAL '1"
                + " hour',clock_timestamp()+INTERVAL '30 minutes') RETURNING ticket_type_id",
            showId,
            total,
            held);
    jdbc.update(
        "INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal) VALUES"
            + " (?,?,1,100000,100000)",
        bookingId,
        id);
    jdbc.update(
        "UPDATE bookings SET subtotal=300000,platform_fee_percent=5,"
            + " platform_fee_amount=15000,total_amount=315000 WHERE booking_id=?",
        bookingId);
    return id;
  }

  protected String bookingCode() {
    return jdbc.queryForObject(
        "SELECT booking_code FROM bookings WHERE booking_id=?", String.class, bookingId);
  }

  protected PaymentNotification notification(String suffix) {
    var n = notification();
    return new PaymentNotification(
        n.provider(),
        n.providerTransactionId() + suffix,
        n.bankReference() + suffix,
        n.accountNumber(),
        n.paymentCode(),
        n.amount(),
        n.paidAt(),
        n.rawPayload());
  }

  protected <T> List<T> parallel(int count, IntFunction<T> action) throws Exception {
    try (var pool = Executors.newFixedThreadPool(count)) {
      CountDownLatch ready = new CountDownLatch(count), start = new CountDownLatch(1);
      var futures = new java.util.ArrayList<Future<T>>();
      for (int i = 0; i < count; i++) {
        final int index = i;
        futures.add(
            pool.submit(
                () -> {
                  ready.countDown();
                  assertTrue(start.await(10, TimeUnit.SECONDS));
                  return action.apply(index);
                }));
      }
      assertTrue(ready.await(10, TimeUnit.SECONDS));
      start.countDown();
      var results = new java.util.ArrayList<T>();
      for (var future : futures) results.add(future.get(30, TimeUnit.SECONDS));
      return results;
    }
  }

  protected void failAfterIssuance(boolean failAtCommit) {
    doAnswer(
            invocation -> {
              invocation.callRealMethod();

              if (failAtCommit) {
                TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                      @Override
                      public void beforeCommit(boolean readOnly) {
                        assertWrittenInsideTransaction(true);
                        throw new ForcedPaymentFailure();
                      }
                    });
              } else {
                assertWrittenInsideTransaction(false);
                throw new ForcedPaymentFailure();
              }
              return null;
            })
        .when(ticketTarget)
        .issueTickets(any());
  }

  protected void assertWrittenInsideTransaction(boolean confirmed) {
    assertTrue(TransactionSynchronizationManager.isActualTransactionActive());

    entityManager.flush();
    assertEquals(2, ticketCount());
    assertEquals(1, count("SELECT count(*) FROM payments WHERE booking_id=?", bookingId));
    assertEquals(
        1,
        count(
            "SELECT count(*) FROM payment_receipts WHERE provider_transaction_id=?",
            transactionId));
    assertEquals(0, stock("reserved_quantity"));
    assertEquals(2, stock("sold_quantity"));
    if (confirmed) assertEquals("CONFIRMED", bookingStatus());
    observedWrites.set(true);
  }

  protected void assertRolledBack() {

    assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    assertEquals("PENDING", bookingStatus());
    assertEquals(
        "PENDING",
        jdbc.queryForObject(
            "SELECT email_status FROM bookings WHERE booking_id=?", String.class, bookingId));
    assertEquals(2, stock("reserved_quantity"));
    assertEquals(0, stock("sold_quantity"));
    assertEquals(0, ticketCount());
    assertEquals(0, count("SELECT count(*) FROM payments WHERE booking_id=?", bookingId));
    assertEquals(
        0,
        count(
            "SELECT count(*) FROM payment_receipts WHERE provider_transaction_id=?",
            transactionId));
    verifyNoInteractions(email, refunds);
  }

  protected void assertCommitted() {
    assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    assertEquals("CONFIRMED", bookingStatus());
    assertEquals(0, stock("reserved_quantity"));
    assertEquals(2, stock("sold_quantity"));
    assertEquals(2, ticketCount());
    assertEquals(
        1,
        count("SELECT count(*) FROM payments WHERE booking_id=? AND status='SUCCESS'", bookingId));
    assertEquals(
        1,
        count(
            "SELECT count(*) FROM payment_receipts WHERE provider_transaction_id=? AND"
                + " status='CONFIRMED' AND payment_id IS NOT NULL",
            transactionId));
  }

  protected PaymentNotification notification() {
    return new PaymentNotification(
        "SEPAY",
        transactionId,
        "bank-" + transactionId,
        "rollback-merchant",
        paymentCode,
        jdbc.queryForObject(
            "SELECT total_amount FROM bookings WHERE booking_id=?", BigDecimal.class, bookingId),
        Instant.now(),
        "{}");
  }

  protected Long insert(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  protected int count(String sql, Object... args) {
    return jdbc.queryForObject(sql, Integer.class, args);
  }

  protected int stock(String column) {
    return count("SELECT " + column + " FROM ticket_types WHERE ticket_type_id=?", typeId);
  }

  protected int ticketCount() {
    return count(
        "SELECT count(*) FROM tickets t JOIN booking_details d ON"
            + " d.booking_detail_id=t.booking_detail_id WHERE d.booking_id=?",
        bookingId);
  }

  protected String bookingStatus() {
    return jdbc.queryForObject(
        "SELECT status FROM bookings WHERE booking_id=?", String.class, bookingId);
  }

  protected static final class ForcedPaymentFailure extends RuntimeException {}
}
