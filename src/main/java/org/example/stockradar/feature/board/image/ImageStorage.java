package org.example.stockradar.feature.board.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/** 사진 파일을 디스크에 둔다 (#275, ADR 0029). 이름은 서버가 만든 번호뿐이라 사용자가 보낸 값이 경로에 들어가지 않는다 */
@Component
public class ImageStorage {

    private final Path directory;

    /** 폴더를 만들거나 쓸 수 없으면 앱이 뜨지 않는다 */
    public ImageStorage(@Value("${app.upload-dir}") String directory) throws IOException {
        this.directory = Files.createDirectories(Path.of(directory).toAbsolutePath());
    }

    /** 디스크에 다 쓴 뒤에 돌아온다. 갑자기 꺼져도 DB에만 있고 파일은 없는 사진이 생기지 않는다 */
    void write(UUID imageId, byte[] jpeg, byte[] smallJpeg) throws IOException {
        write(path(imageId), jpeg);
        write(smallPath(imageId), smallJpeg);
    }

    private static void write(Path file, byte[] jpeg) throws IOException {
        Files.write(file, jpeg, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, StandardOpenOption.DSYNC);
    }

    void delete(UUID imageId) throws IOException {
        Files.deleteIfExists(smallPath(imageId));
        Files.deleteIfExists(path(imageId));
    }

    Path path(UUID imageId) {
        return directory.resolve(imageId + ".jpg");
    }

    /** 목록에 보이는 작은 사진 (#338) */
    Path smallPath(UUID imageId) {
        return directory.resolve(imageId + "-small.jpg");
    }
}
