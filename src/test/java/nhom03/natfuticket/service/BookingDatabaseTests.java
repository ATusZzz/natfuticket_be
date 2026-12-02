package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.CreateBookingRequest;
import nhom03.natfuticket.dto.response.BookingResponse;
import nhom03.natfuticket.job.BookingExpirationJob;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import jakarta.persistence.EntityManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@EnabledIfSystemProperty(named="natfu.test.database",matches="true")
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev_nwte",
    "spring.datasource.username=natfu_verify","spring.datasource.password=",
    "spring.data.redis.url=redis://127.0.0.1:1","spring.jpa.show-sql=false",
    "spring.mail.username=test@example.invalid","spring.mail.password=test-only"
})
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@WithMockUser(roles="CUSTOMER")
class BookingDatabaseTests {
    @Autowired BookingService service;
    @Autowired BookingExpirationService expiration;
    @Autowired BookingExpirationJob job;
    @Autowired EntityManager entityManager;
    @Autowired EventService events;
    private final FixtureDatabase database = new FixtureDatabase();

    private class FixtureDatabase {
        private jakarta.persistence.Query query(String sql,Object... values) {
            var query=entityManager.createNativeQuery(sql);
            for(int i=0;i<values.length;i++) query.setParameter(i+1,values[i]);
            return query;
        }
        void update(String sql,Object... values) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> query(sql,values).executeUpdate());
        }
        <T> T queryForObject(String sql,Class<T> type,Object... values) {
            return new TransactionTemplate(transactionManager).execute(status -> {
                var query=entityManager.createNativeQuery(sql,type);
                for(int i=0;i<values.length;i++) query.setParameter(i+1,values[i]);
                return type.cast(query.getSingleResult());
            });
        }
        void execute(String sql) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> query(sql).getResultList());
        }
    }
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired nhom03.natfuticket.repository.AccountRepository accounts;
    @Autowired tools.jackson.databind.ObjectMapper mapper;

    @BeforeEach void setup() {
        database.update("DELETE FROM booking_details WHERE booking_id IN (SELECT booking_id FROM bookings WHERE user_id>=2000)");
        database.update("DELETE FROM bookings WHERE user_id>=2000");
        for(int i=2000;i<2120;i++) {
            database.update("INSERT INTO accounts(account_id,email,password_hash,role,is_active,is_email_verified) VALUES (?,?,'test','CUSTOMER',true,true) ON CONFLICT(account_id) DO UPDATE SET role='CUSTOMER',is_active=true,is_email_verified=true",i,"booking"+i+"@example.invalid");
            database.update("INSERT INTO users(user_id,account_id,full_name) VALUES (?,?,'Booking test') ON CONFLICT(user_id) DO NOTHING",i,i);
        }
        database.update("UPDATE events SET status='PUBLISHED',start_date=clock_timestamp()+INTERVAL '1 day',end_date=clock_timestamp()+INTERVAL '2 days' WHERE event_id=1");
        database.update("UPDATE shows SET status='SCHEDULED',start_time=clock_timestamp()+INTERVAL '1 day',end_time=clock_timestamp()+INTERVAL '1 day 2 hours' WHERE show_id=1");
        database.update("UPDATE ticket_types SET total_quantity=100,sold_quantity=0,reserved_quantity=0,max_per_order=8,price=100000,sale_start_at=clock_timestamp()-INTERVAL '1 hour',sale_end_at=clock_timestamp()+INTERVAL '1 hour' WHERE ticket_type_id=1");
        database.update("UPDATE system_settings SET platform_fee_percent=5,ticket_hold_minutes=15,max_tickets_per_order=10 WHERE settings_id=1");
    }

    private CreateBookingRequest request(int quantity) {
        return new CreateBookingRequest(1L,"Nguyễn Phúc","contact@example.invalid","0901234567",
                List.of(new CreateBookingRequest.Item(1L,quantity)),BigDecimal.valueOf(105000L*quantity));
    }
    private String key() { return UUID.randomUUID().toString(); }
    private int held() { return database.queryForObject("SELECT reserved_quantity FROM ticket_types WHERE ticket_type_id=1",Integer.class); }
    private List<Object> concurrently(int threads, java.util.function.IntFunction<Object> action) throws Exception {
        var pool=Executors.newFixedThreadPool(threads);
        var start=new CountDownLatch(1);
        try {
            var futures=new ArrayList<Future<Object>>();
            for(int i=0;i<threads;i++) { final int n=i; futures.add(pool.submit(()->{
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("test","",List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
                try { start.await(); return action.apply(n); }
                catch(RuntimeException ex) { return ex; }
                finally { SecurityContextHolder.clearContext(); }
            })); }
            start.countDown(); var results=new ArrayList<Object>();
            for(var future:futures) results.add(future.get(25,TimeUnit.SECONDS));
            return results;
        } finally { pool.shutdownNow(); }
    }

    @Test void createsSnapshotAndIdempotentRetry() {
        String key=key(); var first=service.create(2000,key,request(2));
        assertEquals("PENDING",first.status()); assertEquals(2,held());
        assertEquals(0,first.platformFeeAmount().compareTo(BigDecimal.valueOf(10000)));
        database.update("UPDATE system_settings SET platform_fee_percent=10 WHERE settings_id=1");
        assertEquals(first.bookingCode(),service.create(2000,key,request(2)).bookingCode());
        assertEquals(2,held());
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.create(2000,key,request(3))).getStatusCode().value());
    }

    @Test void concurrentSameKeyMakesOneOrder() throws Exception {
        String key=key(); var results=concurrently(8,n->service.create(2000,key,request(1)));
        assertTrue(results.stream().allMatch(BookingResponse.class::isInstance),results.toString());
        assertEquals(1,results.stream().map(r->((BookingResponse)r).bookingCode()).distinct().count()); assertEquals(1,held());
    }
    @Test void differentKeysStillAllowOnlyOnePendingPerBuyer() throws Exception {
        var results=concurrently(8,n->service.create(2000,key(),request(1)));
        assertEquals(1,results.stream().filter(BookingResponse.class::isInstance).count()); assertEquals(1,held());
        assertEquals(7,results.stream().filter(r->r instanceof ResponseStatusException ex && ex.getStatusCode().value()==409).count());
    }
    @Test void competingBuyersCannotOversell() throws Exception {
        database.update("UPDATE ticket_types SET max_per_order=5,total_quantity=5 WHERE ticket_type_id=1");
        var results=concurrently(12,n->service.create(2000+n,key(),request(1)));
        assertEquals(5,results.stream().filter(BookingResponse.class::isInstance).count(),results.toString()); assertEquals(5,held());
        assertEquals(7,results.stream().filter(r->r instanceof ResponseStatusException ex && ex.getStatusCode().value()==409).count());
    }
    @Test void cancellationAndExpirationDoNotReleaseTwice() throws Exception {
        var order=service.create(2000,key(),request(3));
        database.update("UPDATE bookings SET booking_date=clock_timestamp()-INTERVAL '2 hours',expires_at=clock_timestamp()-INTERVAL '1 hour' WHERE booking_code=?",order.bookingCode());
        var results=concurrently(6,n->{ if(n%2==0) return service.cancel(2000,order.bookingCode()); expiration.expire(2000,order.bookingCode()); return "expired"; });
        assertFalse(results.stream().anyMatch(Throwable.class::isInstance),results.toString()); assertEquals(0,held());
        assertEquals("HOLD_EXPIRED",service.get(2000,order.bookingCode()).cancelReason());
    }
    @Test void anExpiredPendingDoesNotPreventNewOrder() {
        var first=service.create(2000,key(),request(2));
        database.update("UPDATE bookings SET booking_date=clock_timestamp()-INTERVAL '2 hours',expires_at=clock_timestamp()-INTERVAL '1 hour' WHERE booking_code=?",first.bookingCode());
        var second=service.create(2000,key(),request(1)); assertNotEquals(first.bookingCode(),second.bookingCode()); assertEquals(1,held());
    }
    @Test void expiryIsCappedBySaleEndAndNoExtraFiveSeconds() {
        database.update("UPDATE ticket_types SET sale_end_at=clock_timestamp()+INTERVAL '3 minutes' WHERE ticket_type_id=1");
        var order=service.create(2000,key(),request(1));
        assertEquals(database.queryForObject("SELECT sale_end_at FROM ticket_types WHERE ticket_type_id=1",java.sql.Timestamp.class).toInstant(),order.expiresAt());
    }
    @Test void ownershipAndStatusFiltersAreEnforced() {
        var order=service.create(2000,key(),request(1));
        assertEquals(404,assertThrows(ResponseStatusException.class,()->service.get(2001,order.bookingCode())).getStatusCode().value());
        assertEquals(404,assertThrows(ResponseStatusException.class,()->service.cancel(2001,order.bookingCode())).getStatusCode().value());
        assertEquals(1,service.list(2000,"PENDING",0,10).total());
        service.cancel(2000,order.bookingCode());
        assertEquals(0,service.list(2000,"PENDING",0,10).total()); assertEquals(1,service.list(2000,"CANCELLED",0,10).total());
    }
    @Test void closedSalesPriceChangesAndLimitsDoNotHoldStock() {
        assertEquals(400,assertThrows(ResponseStatusException.class,()->service.create(2000,key(),request(11))).getStatusCode().value());
        database.update("UPDATE ticket_types SET price=200000 WHERE ticket_type_id=1");
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.create(2000,key(),request(1))).getStatusCode().value());
        database.update("UPDATE ticket_types SET sale_end_at=clock_timestamp()-INTERVAL '1 minute' WHERE ticket_type_id=1");
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.create(2000,key(),request(1))).getStatusCode().value()); assertEquals(0,held());
    }
    @Test void databaseFailureRollsBackOrderAndInventory() {
        assertThrows(RuntimeException.class,()->new TransactionTemplate(transactionManager).execute(status->{
            service.create(2000,key(),request(2)); database.execute("SELECT 1/0"); return null;
        }));
        assertEquals(0,held()); assertEquals(0,service.list(2000,null,0,10).total());
    }
    @Test void jobProcessesAtMost100OrdersIncludingLockedAccounts() {
        database.update("UPDATE ticket_types SET total_quantity=200,reserved_quantity=101 WHERE ticket_type_id=1");
        for(int i=2000;i<2101;i++) {
            Long id=database.queryForObject("INSERT INTO bookings(user_id,booking_code,contact_name,contact_email,contact_phone,booking_date,expires_at,status,subtotal,total_amount) VALUES (?,?,'Test','contact@example.invalid','0901234567',clock_timestamp()-INTERVAL '2 hours',clock_timestamp()-INTERVAL '1 hour','PENDING',100000,100000) RETURNING booking_id",Long.class,i,"BATCH-"+i);
            database.update("INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal) VALUES (?,1,1,100000,100000)",id);
        }
        database.update("UPDATE accounts SET is_active=false WHERE account_id=2000");
        job.expireBookings(); assertEquals(1,held());
        job.expireBookings(); assertEquals(0,held());
    }
    private List<MockHttpServletRequestBuilder> bookingApiRequests() throws Exception {
        return List.of(
                get("/api/users/bookings"),
                get("/api/bookings/NATFU-SECURITY"),
                get("/api/bookings/by-request/" + key()),
                post("/api/bookings").with(csrf()).header("Idempotency-Key", key())
                        .contentType("application/json").content(mapper.writeValueAsString(request(1))),
                post("/api/bookings/NATFU-SECURITY/cancel").with(csrf())
        );
    }

    @Test void bookingApisRejectRolesOtherThanCustomer() throws Exception {
        for (String role : List.of("ADMIN", "ORGANIZER", "STAFF")) {
            for (var request : bookingApiRequests()) {
                mvc.perform(request.with(user("security-test").roles(role)))
                        .andExpect(status().isForbidden());
            }
        }
        assertEquals(0, held());
    }

    @Test void bookingApisRequireAuthentication() throws Exception {
        for (var request : bookingApiRequests()) {
            mvc.perform(request.with(anonymous())).andExpect(status().isUnauthorized());
        }
        assertEquals(0, held());
    }

    @Test void apiValidatesBodyKeyAndCsrfAndListsOnlyOwner() throws Exception {
        var actor=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(
                new nhom03.natfuticket.security.CustomerUserDetails(accounts.findById(2000L).orElseThrow()));
        String json=mapper.writeValueAsString(request(1));
        String bookingKey = key();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bookings").with(actor)
                .contentType("application/json").content(json)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bookings").with(actor)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .contentType("application/json").content(json)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bookings").with(actor)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("Idempotency-Key",key()).contentType("application/json").content(json.replace("0901234567","123")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bookings").with(actor)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("Idempotency-Key",bookingKey).contentType("application/json").content(json))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("PENDING"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/users/bookings").with(actor).param("status","PENDING"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.total").value(1));
        String code = service.findByKey(2000, bookingKey).bookingCode();
        mvc.perform(get("/api/bookings/by-request/" + bookingKey).with(actor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookingCode").value(code));
        mvc.perform(get("/api/bookings/" + code).with(actor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookingCode").value(code));
        mvc.perform(post("/api/bookings/" + code + "/cancel").with(actor).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test void confirmedOrderCannotBeCancelled() {
        var order=service.create(2000,key(),request(1));
        database.update("UPDATE bookings SET status='CONFIRMED' WHERE booking_code=?",order.bookingCode());
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.cancel(2000,order.bookingCode())).getStatusCode().value());
    }

    @Test void failureInOneTicketTypeDoesNotReserveOthers() {
        database.update("UPDATE ticket_types SET sold_quantity=total_quantity WHERE ticket_type_id=2");
        var request=new CreateBookingRequest(1L,"Test","contact@example.invalid","0901234567",
                List.of(new CreateBookingRequest.Item(1L,1),new CreateBookingRequest.Item(2L,1)),BigDecimal.ZERO);
        assertThrows(ResponseStatusException.class,()->service.create(2000,key(),request)); assertEquals(0,held());
        assertEquals(0,service.list(2000,null,0,10).total());
    }
    @Test void organizerInventoryAndSalesStatusFollowReservations() {
        var order=service.create(2000,key(),request(2));
        var inventory=events.getTicketQuantities(1L,2L).shows().stream().flatMap(show->show.ticketTypes().stream())
                .filter(ticket->ticket.ticketTypeId()==1L).findFirst().orElseThrow();
        assertEquals(2,inventory.heldQuantity()); assertEquals(98,inventory.availableQuantity());
        var sales=events.getTicketSalesStatuses(1L,2L).shows().stream().flatMap(show->show.ticketTypes().stream())
                .filter(ticket->ticket.ticketTypeId()==1L).findFirst().orElseThrow();
        assertEquals(98,sales.remainingQuantity());
        service.cancel(2000,order.bookingCode());
        assertEquals(0,events.getTicketQuantities(1L,2L).shows().stream().flatMap(show->show.ticketTypes().stream())
                .filter(ticket->ticket.ticketTypeId()==1L).findFirst().orElseThrow().heldQuantity());
    }

}
