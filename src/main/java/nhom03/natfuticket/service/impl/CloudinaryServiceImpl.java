package nhom03.natfuticket.service.impl;

import com.cloudinary.Cloudinary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.CloudinaryUploadResult;
import nhom03.natfuticket.service.CloudinaryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CloudinaryServiceImpl implements CloudinaryService {
    private final Cloudinary cloudinary;

    @Override
    public CloudinaryUploadResult upload(MultipartFile file) {
        try {
            Map<?, ?> result = cloudinary.uploader().upload(
                    file.getBytes(),
                    Map.of(
                            "folder", "natfu_ticket",
                            "resource_type", "image",
                            "allowed_formats", List.of("jpg", "png", "webp")
                    )
            );

            String url = result.get("secure_url").toString();
            String publicId = result.get("public_id").toString();

            return new CloudinaryUploadResult(url, publicId);

        } catch (IOException e) {
            throw new RuntimeException("Không thể upload hình ảnh", e);
        }
    }

    @Override
    public void delete(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return;
        }

        try {
            cloudinary.uploader().destroy(
                    publicId,
                    Map.of(
                            "resource_type", "image",
                            "invalidate", true
                    )
            );
        } catch (IOException | RuntimeException ex) {
            log.error("Không thể xóa hình ảnh {} trên Cloudinary.",
                    publicId, ex);
        }
    }


    @Override
    public void registerRollbackCleanup(String publicId) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) {
                            delete(publicId);
                        } else if (status == STATUS_UNKNOWN) {
                            log.warn("Không xác định được kết quả transaction, cần kiểm tra ảnh: {}",
                                    publicId);
                        }
                    }
                }
        );
    }
}
