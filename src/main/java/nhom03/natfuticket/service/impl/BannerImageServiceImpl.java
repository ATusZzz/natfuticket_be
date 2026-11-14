package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.AdminBannerImageRequest;
import nhom03.natfuticket.dto.response.BannerImageResponse;
import nhom03.natfuticket.service.BannerImageService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.ImageIO;

@Service
public class BannerImageServiceImpl implements BannerImageService {
    private final Path storage;

    public BannerImageServiceImpl(
            @Value("${app.banners.storage-dir:./uploads/banners}") String storage) {
        this.storage = Path.of(storage).toAbsolutePath().normalize();
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public BannerImageResponse upload(AdminBannerImageRequest request) {
        var file = request.file();
        if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Ảnh phải có dung lượng từ 1 byte đến 5 MB.");
        }
        try {
            byte[] bytes = file.getBytes();
            String format;
            try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw invalid();
                var reader = readers.next();
                try {
                    reader.setInput(input);
                    format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    if ((!format.equals("png") && !format.equals("jpeg"))
                            || width <= 0
                            || height <= 0
                            || width > 4096
                            || height > 4096) throw invalid();
                    // Decode to reject truncated files, then re-encode to remove embedded
                    // metadata/content.
                    var image = reader.read(0);
                    Files.createDirectories(storage);
                    String name = UUID.randomUUID() + (format.equals("png") ? ".png" : ".jpg");
                    ImageIO.write(image, format, storage.resolve(name).toFile());
                    return new BannerImageResponse("/api/banners/images/" + name);
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Không thể đọc hoặc lưu ảnh. Hãy chọn ảnh PNG/JPEG hợp lệ.");
        }
    }

    @Override
    public Resource read(String name) {
        if (!name.matches("[a-f0-9-]{36}\\.(png|jpg)"))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh.");
        Path file = storage.resolve(name).normalize();
        if (!file.startsWith(storage) || !Files.isRegularFile(file))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh.");
        return new FileSystemResource(file);
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Chỉ nhận ảnh PNG/JPEG hợp lệ, tối đa 4096 x 4096 pixel.");
    }
}
