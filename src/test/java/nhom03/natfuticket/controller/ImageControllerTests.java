package nhom03.natfuticket.controller;

import nhom03.natfuticket.dto.CloudinaryUploadResult;
import nhom03.natfuticket.service.CloudinaryService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class ImageControllerTests {
    @Test
    void acceptsTenMegabytesAndRejectsLargerFilesBeforeUpload() {
        class FakeCloud implements CloudinaryService {
            int uploads;
            public CloudinaryUploadResult upload(MultipartFile file) {
                uploads++;
                return new CloudinaryUploadResult("https://example.test/image.png", "test-image");
            }
            public void delete(String publicId) {}
            public void registerRollbackCleanup(String publicId) {}
        }
        var cloud = new FakeCloud();
        var controller = new ImageController(cloud);
        int tenMb = 10 * 1024 * 1024;
        var allowed = new MockMultipartFile("file", "map.png", "image/png", new byte[tenMb]);
        assertEquals(HttpStatus.CREATED, controller.upload(allowed).getStatusCode());
        var oversized = new MockMultipartFile("file", "map.png", "image/png", new byte[tenMb + 1]);
        var exception = assertThrows(ResponseStatusException.class, () -> controller.upload(oversized));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("Ảnh không được vượt quá 10 MB.", exception.getReason());
        assertEquals(1, cloud.uploads);
    }
}
