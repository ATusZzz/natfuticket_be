package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.CloudinaryUploadResult;
import org.springframework.web.multipart.MultipartFile;

public interface CloudinaryService {
    CloudinaryUploadResult upload(MultipartFile file);
    void delete(String publicId);
    void registerRollbackCleanup(String publicId);
}
