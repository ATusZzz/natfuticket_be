package nhom03.natfuticket.service;

import com.cloudinary.Cloudinary;
import nhom03.natfuticket.config.CloudinaryConfig;
import nhom03.natfuticket.service.impl.CloudinaryServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// Chạy riêng khi cần xác nhận upload/xóa thật; không gửi mail hay truy cập DB.
@EnabledIfSystemProperty(named = "natfu.test.cloudinary", matches = "true")
@SpringBootTest(classes = {CloudinaryConfig.class, CloudinaryServiceImpl.class},
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CloudinaryConnectionTests {
    @Autowired private CloudinaryService service;
    @Autowired private Cloudinary cloudinary;

    @Test
    void uploadsActualPngAndDeletesItOnRollback() throws Exception {
        cloudinary.config.timeout = 15000;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", bytes);
        String publicId = null;
        TransactionSynchronizationManager.initSynchronization();
        try {
            var uploaded = service.upload(new MockMultipartFile(
                    "avatar", "profile-connection-test.png", "image/png", bytes.toByteArray()));
            publicId = uploaded.publicId();
            assertTrue(uploaded.imageUrl().startsWith("https://res.cloudinary.com/"));
            assertEquals(publicId, cloudinary.api().resource(publicId, Map.of()).get("public_id"));
            service.registerRollbackCleanup(publicId);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            // not found xác nhận service đã xóa file, không chỉ nuốt lỗi kết nối.
            assertEquals("not found", cloudinary.uploader().destroy(publicId, Map.of()).get("result"));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            if (publicId != null) {
                cloudinary.uploader().destroy(publicId, Map.of("invalidate", true));
            }
        }
    }
}
