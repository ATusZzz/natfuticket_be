package nhom03.natfuticket.controller;

import nhom03.natfuticket.dto.response.UploadImageResponse;
import nhom03.natfuticket.dto.CloudinaryUploadResult;
import nhom03.natfuticket.service.CloudinaryService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** Upload ảnh sự kiện lên Cloudinary và trả về URL công khai để lưu vào database. */
@RestController
@RequestMapping("/api/images")
public class ImageController {

    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp"
    );

    private final CloudinaryService cloudinaryService;

    public ImageController(CloudinaryService cloudinaryService) {
        this.cloudinaryService = cloudinaryService;
    }

    @PostMapping("/upload")
    public ResponseEntity<UploadImageResponse> upload(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ảnh.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ảnh không được vượt quá 10 MB.");
        }
        String extension = EXTENSIONS.get(file.getContentType());
        if (extension == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ hỗ trợ ảnh PNG, JPG hoặc WEBP.");
        }
        try {
            CloudinaryUploadResult uploaded = cloudinaryService.upload(file);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new UploadImageResponse(uploaded.imageUrl(), uploaded.publicId()));
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể tải ảnh lên Cloudinary. Vui lòng thử lại.", ex);
        }
    }
}

