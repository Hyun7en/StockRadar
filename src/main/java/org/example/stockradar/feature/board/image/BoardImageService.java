package org.example.stockradar.feature.board.image;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardImageDto;
import org.example.stockradar.feature.board.entity.BoardImage;
import org.example.stockradar.feature.board.repository.BoardImageRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.core.io.InputStreamSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/** 글에 붙일 사진을 올리고, 보여 주고, 붙지 않은 것을 지운다 (#275, ADR 0029) */
@Slf4j
@Service
@RequiredArgsConstructor
public class BoardImageService {

    static final int UPLOADS_PER_HOUR = 20;
    static final long MAX_TOTAL_BYTES = 5L * 1024 * 1024 * 1024;
    static final Duration KEEP_UNATTACHED = Duration.ofHours(24);

    private final BoardImageRepository imageRepository;
    private final MemberRepository memberRepository;
    private final RedisRateLimiter rateLimiter;
    private final JpegRewriter jpegRewriter;
    private final ImageStorage storage;
    private final TransactionTemplate transactionTemplate;

    /** 올리기 횟수를 센다. 거절할 파일도 세도록 파일을 읽기 전에 부른다 */
    public void countUpload(String memberId) {
        if (!rateLimiter.tryAcquire("IMAGE_UPLOAD:" + memberId, UPLOADS_PER_HOUR, Duration.ofHours(1))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "사진은 1시간에 " + UPLOADS_PER_HOUR + "번까지 올릴 수 있습니다. 잠시 후 다시 올려 주세요.");
        }
    }

    /**
     * 다시 만든 JPEG만 저장한다. 파일을 먼저 쓰고 DB에 넣어, DB에만 있고 파일은 없는 사진이 생기지 않는다.
     * 동시에 올리면 전체 용량을 몇 장만큼 넘을 수 있다
     */
    public BoardImageDto upload(String memberId, InputStreamSource file) throws IOException {
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        JpegRewriter.Jpeg jpeg = jpegRewriter.rewrite(file);
        long sizeBytes = (long) jpeg.bytes().length + jpeg.small().length;
        if (imageRepository.sumSizeBytes() + sizeBytes > MAX_TOTAL_BYTES) {
            throw new BusinessException(ErrorCode.IMAGE_STORAGE_FULL); // 500번대라 오류 로그로 남는다
        }

        BoardImage image = new BoardImage(UUID.randomUUID(), member, jpeg.width(), jpeg.height(), sizeBytes);
        boolean saved = false;
        try {
            storage.write(image.getImageId(), jpeg.bytes(), jpeg.small());
            imageRepository.save(image);
            saved = true;
        } finally {
            if (!saved) {
                deleteLeftover(image.getImageId());
            }
        }
        return new BoardImageDto(image.getImageId(), image.getWidth(), image.getHeight());
    }

    private void deleteLeftover(UUID imageId) {
        try {
            storage.delete(imageId);
        } catch (IOException e) { // 저장에 실패한 원래 이유를 가리지 않는다
            log.error("저장하지 못한 사진의 파일이 남았습니다: imageId={}", imageId, e);
        }
    }

    /** 지우지 않은 글에 붙은 사진의 파일 */
    public Path findFile(UUID imageId) {
        if (!imageRepository.isVisible(imageId)) {
            throw new BusinessException(ErrorCode.IMAGE_NOT_FOUND);
        }
        Path file = storage.path(imageId);
        if (!Files.isRegularFile(file)) {
            // DB만 옛 백업으로 되돌리면 생길 수 있다 (docs/deploy.md)
            log.error("글에 붙은 사진의 파일이 없습니다: imageId={}", imageId);
            throw new BusinessException(ErrorCode.IMAGE_NOT_FOUND);
        }
        return file;
    }

    /** 목록에 보이는 작은 사진 (#338). 볼 수 있는 때는 원본과 같다. 작은 사진을 만들기 전에 올린 것은 원본을 준다 */
    public Path findSmallFile(UUID imageId) {
        Path file = findFile(imageId);
        Path small = storage.smallPath(imageId);
        return Files.isRegularFile(small) ? small : file;
    }

    /** 글에 붙지 않은 지 하루가 지난 사진을 매일 지운다. 새벽 2시에 완전히 지운 글의 사진도 여기서 지운다 */
    @Scheduled(cron = "0 20 2 * * *")
    public void deleteUnattached() {
        LocalDateTime before = LocalDateTime.now().minus(KEEP_UNATTACHED);
        int deleted = 0;
        for (UUID imageId : imageRepository.findUnattachedBefore(before)) {
            try {
                if (deleteUnattached(imageId, before)) {
                    deleted++;
                }
            } catch (UncheckedIOException e) {
                log.error("사진 파일을 지우지 못해 내일 다시 지웁니다: imageId={}", imageId, e);
            }
        }
        log.info("글에 붙지 않은 사진 삭제: {}장", deleted);
    }

    /** DB 줄을 지운(잠근) 상태에서 파일을 지운다. 그사이 글에 붙었으면 건드리지 않고, 파일을 못 지우면 줄도 되돌려 다음 날 다시 한다 */
    private boolean deleteUnattached(UUID imageId, LocalDateTime before) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            if (imageRepository.deleteUnattached(imageId, before) == 0) {
                return false;
            }
            try {
                storage.delete(imageId);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return true;
        }));
    }
}
