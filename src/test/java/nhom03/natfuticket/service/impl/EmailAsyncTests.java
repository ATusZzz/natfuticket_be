package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.*;
import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.EmailService;
import nhom03.natfuticket.service.PDFService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(EmailAsyncTests.Config.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class EmailAsyncTests {
  @Autowired private EmailService email;
  @Autowired private BookingRepository bookings;

  @Test
  void springAsyncReturnsWhileDeliveryWorkerIsStillBlocked() throws Exception {
    // Kiểm tra: proxy Async trả về trước khi tác vụ gửi email hoàn tất.
    CountDownLatch entered = new CountDownLatch(1),
        release = new CountDownLatch(1),
        finished = new CountDownLatch(1);
    when(bookings.claimEmail(7L))
        .thenAnswer(
            i -> {
              entered.countDown();
              try {
                assertTrue(release.await(5, TimeUnit.SECONDS));
              } finally {
                finished.countDown();
              }
              return 0;
            });
    try (var caller = Executors.newSingleThreadExecutor()) {
      Future<?> response = caller.submit(() -> email.sendPaymentConfirmationAsync(7L));
      try {
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        response.get(1, TimeUnit.SECONDS);
        assertEquals(1, finished.getCount());
      } finally {
        release.countDown();
      }
      assertTrue(finished.await(3, TimeUnit.SECONDS));
    }
  }

  @Configuration
  @EnableAsync
  static class Config {
    @Bean
    BookingRepository bookings() {
      return mock(BookingRepository.class);
    }

    @Bean(name = "mailExecutor")
    ThreadPoolTaskExecutor mailExecutor() {
      var executor = new ThreadPoolTaskExecutor();
      executor.setCorePoolSize(1);
      executor.setMaxPoolSize(1);
      executor.setQueueCapacity(2);
      executor.setThreadNamePrefix("test-mail-");
      return executor;
    }

    @Bean
    EmailService emailService(BookingRepository bookings, ThreadPoolTaskExecutor executor) {
      return new EmailServiceImpl(
          mock(JavaMailSender.class),
          bookings,
          mock(PaymentRepository.class),
          mock(PaymentReceiptRepository.class),
          mock(PDFService.class),
          mock(SePayConfig.class),
          executor);
    }
  }
}
