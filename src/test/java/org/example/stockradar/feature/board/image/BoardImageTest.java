package org.example.stockradar.feature.board.image;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardImageDto;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.BoardWriteGuard;
import org.example.stockradar.feature.board.service.ReportCloser;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;

/** 글에 사진 붙이기 (#275). 잠금과 외래 키까지 보도록 실제 MySQL에서 커밋하고, 파일은 임시 폴더에 쓴다 */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardImageService.class, BoardImageLinker.class, JpegRewriter.class, ImageStorage.class,
        BoardService.class, ReportCloser.class, BoardWriteGuard.class})
class BoardImageTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");
    @TempDir
    static Path uploads;

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) {
        registry.add("app.upload-dir", uploads::toString);
    }

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter;
    @MockitoSpyBean ImageStorage storage;

    @Autowired BoardImageService imageService;
    @Autowired BoardService boardService;
    @Autowired MemberRepository memberRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired EntityManagerFactory emf;

    private String me;
    private String other;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM board_image");
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
        given(passwordEncoder.encode(anyString())).willReturn("hash");
        given(passwordEncoder.matches("pw12", "hash")).willReturn(true);
        me = member();
        other = member();
    }

    private String member() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "hash", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private UUID upload(String memberId) throws IOException {
        return imageService.upload(memberId, new ByteArrayResource(TestJpeg.jpeg(40, 30))).imageId();
    }

    private static BoardRequestDto request(List<UUID> imageIds) {
        return BoardRequestDto.builder().boardTitle("제목").content("본문").category(BoardCategory.FREE).imageIds(imageIds).build();
    }

    private static BoardRequestDto guestRequest(List<UUID> imageIds) {
        return BoardRequestDto.builder().boardTitle("제목").content("본문").category(BoardCategory.FREE).imageIds(imageIds)
                .guestNickname("지나가는이").guestPassword("pw12").build();
    }

    private Long write(String memberId, UUID... imageIds) {
        return boardService.saveBoard(request(List.of(imageIds)), memberId).getBoardId();
    }

    private List<UUID> imagesOf(Long boardId) {
        return boardService.findBoard(boardId).images().stream().map(BoardImageDto::imageId).toList();
    }

    /** 올리거나 뗀 지 하루가 넘은 것으로 만든다 */
    private void makeOld(UUID imageId) {
        jdbc.update("UPDATE board_image SET unattached_at = ? WHERE image_id = ?", LocalDateTime.now().minusHours(25), imageId.toString());
    }

    private boolean rowExists(UUID imageId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM board_image WHERE image_id = ?", Integer.class, imageId.toString()) == 1;
    }

    private boolean fileExists(UUID imageId) {
        boolean exists = Files.exists(uploads.resolve(imageId + ".jpg"));
        assertThat(Files.exists(uploads.resolve(imageId + "-small.jpg"))).as("작은 사진은 원본과 함께 있거나 없다").isEqualTo(exists);
        return exists;
    }

    private static List<String> files() throws IOException {
        try (Stream<Path> files = Files.list(uploads)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static void assertRejected(Callable<?> action, ErrorCode code) {
        assertThatThrownBy(action::call).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void assertNotVisible(UUID imageId) {
        assertRejected(() -> imageService.findFile(imageId), ErrorCode.IMAGE_NOT_FOUND);
        assertRejected(() -> imageService.findSmallFile(imageId), ErrorCode.IMAGE_NOT_FOUND);
    }

    // ---- 올리기

    @Test
    void 저장된_파일에는_위치_정보와_올린_내용이_없고_이름은_서버가_정한다() throws IOException {
        BoardImageDto uploaded = imageService.upload(me, new ByteArrayResource(
                TestJpeg.withHiddenText(TestJpeg.jpeg(1600, 1200), "GPS 37.5665 126.9780")));

        assertThat(uploaded.width()).isEqualTo(1600);
        assertThat(uploaded.height()).isEqualTo(1200);
        byte[] saved = Files.readAllBytes(uploads.resolve(uploaded.imageId() + ".jpg"));
        assertThat(new String(saved, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "GPS", "37.5665");
        byte[] small = Files.readAllBytes(uploads.resolve(uploaded.imageId() + "-small.jpg"));
        assertThat(new String(small, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "GPS", "37.5665");
        assertThat(jdbc.queryForObject("SELECT size_bytes FROM board_image", Long.class)).isEqualTo((long) saved.length + small.length);
    }

    @Test
    void 거절한_파일은_파일도_줄도_남기지_않는다() throws IOException {
        List<String> before = files();

        assertRejected(() -> imageService.upload(me, new ByteArrayResource(TestJpeg.image("png", 30, 20))), ErrorCode.INVALID_IMAGE);

        assertThat(files()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board_image", Integer.class)).isZero();
    }

    @Test
    void 전체_용량이_차면_이유와_함께_거절한다() throws IOException {
        List<String> before = files();
        jdbc.update("INSERT INTO board_image (image_id, width, height, size_bytes, unattached_at) VALUES (?, 1, 1, ?, NOW(6))",
                UUID.randomUUID().toString(), BoardImageService.MAX_TOTAL_BYTES - 10);

        assertRejected(() -> upload(me), ErrorCode.IMAGE_STORAGE_FULL);

        assertThat(files()).isEqualTo(before);
    }

    @Test
    void 파일을_쓴_뒤_DB에_넣지_못하면_파일도_지운다() throws IOException {
        List<String> before = files();
        // 파일을 쓰는 사이에 회원이 탈퇴해 외래 키에 걸린다
        willAnswer(call -> {
            call.callRealMethod();
            assertThat(files()).hasSize(before.size() + 2);
            return jdbc.update("DELETE FROM member WHERE member_id = ?", me);
        }).given(storage).write(any(), any(), any());

        assertThatThrownBy(() -> upload(me)).isNotInstanceOf(AssertionError.class);

        assertThat(files()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board_image", Integer.class)).isZero();
    }

    @Test
    void 작은_사진을_쓰지_못하면_원본도_줄도_남기지_않는다() throws IOException {
        List<String> before = files();
        Path[] taken = new Path[1];
        // 원본은 쓰고 작은 사진에서 실패하게 같은 이름의 폴더를 먼저 둔다
        willAnswer(call -> {
            taken[0] = Files.createDirectory(uploads.resolve(call.getArgument(0) + "-small.jpg"));
            return call.callRealMethod();
        }).given(storage).write(any(), any(), any());

        assertThatThrownBy(() -> upload(me)).isInstanceOf(IOException.class);

        assertThat(taken[0]).isNotNull();
        assertThat(files()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board_image", Integer.class)).isZero();
    }

    // ---- 붙이기

    @Test
    void 글_상세에_보낸_순서대로_나오고_목록에는_첫_사진의_번호만_있다() throws IOException {
        UUID first = upload(me);
        UUID second = upload(me);
        Long boardId = write(me, second, first);

        assertThat(boardService.findBoard(boardId).images())
                .containsExactly(new BoardImageDto(second, 40, 30), new BoardImageDto(first, 40, 30));
        assertThat(boardService.findBoards(null, null, null, PageRequest.of(0, 10)).getContent())
                .isNotEmpty().allSatisfy(board -> assertThat(board.images()).isNull());
        assertThat(boardService.findBoard(write(me)).images()).isEmpty();
        assertThat(thumbnailOf(boardId)).isEqualTo(second);

        boardService.updateBoard(boardId, request(List.of(first)), me); // 첫 사진을 빼면 다음 사진이 첫 사진이다
        assertThat(thumbnailOf(boardId)).isEqualTo(first);
        boardService.updateBoard(boardId, request(List.of()), me);
        assertThat(thumbnailOf(boardId)).isNull();
    }

    private UUID thumbnailOf(Long boardId) {
        return boardService.findBoards(null, null, null, PageRequest.of(0, 10)).getContent().stream()
                .filter(board -> board.boardId().equals(boardId)).findFirst().orElseThrow().thumbnail();
    }

    @Test
    void 목록을_읽는_쿼리_수는_사진_있는_글이_늘어도_같다() throws IOException {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        write(me, upload(me));
        statistics.clear();
        PageRequest page = PageRequest.of(0, 50);
        boardService.findBoards(null, null, null, page);
        long before = statistics.getPrepareStatementCount();

        write(me, upload(me), upload(me));
        write(other, upload(other));
        statistics.clear();
        assertThat(boardService.findBoards(null, null, null, page).getContent())
                .filteredOn(board -> board.thumbnail() != null).hasSizeGreaterThanOrEqualTo(3);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(before);
    }

    @Test
    void 남의_사진과_다른_글의_사진과_없는_번호는_거절하고_글도_저장하지_않는다() throws IOException {
        UUID mine = upload(me);
        UUID attached = upload(me);
        write(me, attached);
        int boards = jdbc.queryForObject("SELECT COUNT(*) FROM board", Integer.class);

        for (UUID bad : List.of(upload(other), attached, UUID.randomUUID())) {
            assertRejected(() -> write(me, mine, bad), ErrorCode.IMAGE_NOT_ATTACHABLE);
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board", Integer.class)).isEqualTo(boards);
        assertThat(jdbc.queryForObject("SELECT board_id FROM board_image WHERE image_id = ?", Long.class, mine.toString())).isNull();
    }

    @Test
    void 고칠_때도_같은_규칙이고_거절하면_글도_사진도_그대로다() throws IOException {
        UUID mine = upload(me);
        Long boardId = write(me, mine);
        UUID elsewhere = upload(me);
        write(me, elsewhere);

        for (UUID bad : List.of(upload(other), elsewhere, UUID.randomUUID())) {
            BoardRequestDto change = BoardRequestDto.builder().boardTitle("바뀐 제목").content("본문").category(BoardCategory.FREE).imageIds(List.of(bad)).build();
            assertRejected(() -> boardService.updateBoard(boardId, change, me), ErrorCode.IMAGE_NOT_ATTACHABLE);
        }

        assertThat(boardService.findBoard(boardId).boardTitle()).isEqualTo("제목");
        assertThat(imagesOf(boardId)).containsExactly(mine);
    }

    @Test
    void 고치면_순서를_바꾸고_빠진_사진은_떼고_새_사진을_붙인다() throws IOException {
        UUID a = upload(me);
        UUID b = upload(me);
        UUID c = upload(me);
        Long boardId = write(me, a, b);

        boardService.updateBoard(boardId, request(List.of(c, a)), me);

        assertThat(imagesOf(boardId)).containsExactly(c, a);
        assertNotVisible(b);
        assertThat(write(me, b)).isNotNull(); // 뗀 사진은 다른 글에 붙일 수 있다

        boardService.updateBoard(boardId, request(List.of()), me);
        assertThat(imagesOf(boardId)).isEmpty();
    }

    @Test
    void 사진_목록이_없는_수정_요청은_사진을_그대로_둔다() throws IOException {
        UUID image = upload(me);
        Long boardId = write(me, image);

        boardService.updateBoard(boardId, new BoardRequestDto("바뀐 제목", "본문"), me);

        assertThat(boardService.findBoard(boardId).boardTitle()).isEqualTo("바뀐 제목");
        assertThat(imagesOf(boardId)).containsExactly(image);
    }

    @Test
    void 비회원_글에는_사진을_붙일_수_없다() throws IOException {
        List<UUID> images = List.of(upload(me));

        assertRejected(() -> boardService.saveGuestBoard(guestRequest(images), "203.0.113.1"), ErrorCode.IMAGE_NOT_ATTACHABLE);

        Long boardId = boardService.saveGuestBoard(guestRequest(null), "203.0.113.1").getBoardId();
        // 로그인한 회원이 비회원 글의 비밀번호를 알아도 마찬가지다
        assertRejected(() -> boardService.updateBoard(boardId, guestRequest(images), me), ErrorCode.IMAGE_NOT_ATTACHABLE);
        boardService.updateBoard(boardId, guestRequest(List.of()), null);
        assertThat(imagesOf(boardId)).isEmpty();
    }

    @Test
    void 같은_사진을_두_글에_동시에_붙이면_하나만_된다() throws Exception {
        for (int round = 0; round < 5; round++) {
            UUID image = upload(me);
            List<Object> results = together(2, i -> write(me, image));

            assertThat(results).filteredOn(Long.class::isInstance).hasSize(1);
            assertThat(results).filteredOn(BusinessException.class::isInstance).hasSize(1)
                    .first().extracting("errorCode").isEqualTo(ErrorCode.IMAGE_NOT_ATTACHABLE);
        }
    }

    @Test
    void 같은_글을_동시에_고쳐도_4장을_넘지_않고_한쪽_목록만_남는다() throws Exception {
        for (int round = 0; round < 5; round++) {
            List<UUID> all = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                all.add(upload(me));
            }
            Long boardId = write(me);
            List<List<UUID>> halves = List.of(all.subList(0, 4), all.subList(4, 8));

            assertThat(together(2, i -> boardService.updateBoard(boardId, request(halves.get(i)), me).getBoardId()))
                    .containsOnly(boardId);

            assertThat(imagesOf(boardId)).isIn(halves);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board_image WHERE board_id = ?", Integer.class, boardId)).isEqualTo(4);
        }
    }

    /** 같은 순간에 시작한다. 결과나 던진 예외를 모은다 */
    private static List<Object> together(int count, java.util.function.IntFunction<Object> action) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            List<Future<Object>> futures = IntStream.range(0, count).mapToObj(i -> pool.submit(() -> {
                start.await();
                return action.apply(i);
            })).toList();
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                try {
                    results.add(future.get(20, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    results.add(e.getCause());
                }
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- 보기

    @Test
    void 지우지_않은_글에_붙은_사진만_보인다() throws IOException {
        UUID image = upload(me);
        assertNotVisible(image); // 아직 붙지 않음
        assertNotVisible(UUID.randomUUID());

        Long boardId = write(me, image);
        assertThat(imageService.findFile(image)).isEqualTo(uploads.resolve(image + ".jpg")).exists();
        assertThat(imageService.findSmallFile(image)).isEqualTo(uploads.resolve(image + "-small.jpg")).exists();

        boardService.deleteBoard(boardId, "pw12", me);
        assertNotVisible(image);
    }

    @Test
    void 줄만_있고_파일이_없으면_없는_사진으로_답한다() throws IOException {
        UUID image = upload(me);
        write(me, image);
        Files.delete(uploads.resolve(image + ".jpg"));

        assertNotVisible(image);
    }

    @Test
    void 작은_사진을_만들기_전에_올린_사진은_원본을_준다() throws IOException {
        UUID image = upload(me);
        write(me, image);
        Files.delete(uploads.resolve(image + "-small.jpg"));

        assertThat(imageService.findSmallFile(image)).isEqualTo(uploads.resolve(image + ".jpg"));
    }

    // ---- 지우기

    @Test
    void 붙지_않은_지_하루가_지난_사진만_파일과_함께_지운다() throws IOException {
        UUID old = upload(me);
        UUID fresh = upload(me);
        UUID attached = upload(me);
        UUID detached = upload(me);
        for (UUID image : List.of(old, attached, detached)) {
            makeOld(image);
        }
        write(me, attached);
        boardService.updateBoard(write(me, detached), request(List.of()), me); // 방금 뗀 사진은 지금부터 하루를 센다

        imageService.deleteUnattached();

        assertThat(rowExists(old)).isFalse();
        assertThat(fileExists(old)).isFalse();
        assertThat(List.of(fresh, attached, detached)).allSatisfy(image -> {
            assertThat(rowExists(image)).isTrue();
            assertThat(fileExists(image)).isTrue();
        });
    }

    @Test
    void 파일_하나를_못_지워도_나머지를_지우고_다음_날_다시_지운다() throws IOException {
        List<UUID> images = List.of(upload(me), upload(me), upload(me));
        images.forEach(this::makeOld);
        UUID stuck = images.get(1);
        willThrow(new IOException("디스크 오류")).willCallRealMethod().given(storage).delete(eq(stuck));

        imageService.deleteUnattached();
        assertThat(images).filteredOn(this::rowExists).containsExactly(stuck);
        assertThat(images).filteredOn(this::fileExists).containsExactly(stuck);

        imageService.deleteUnattached();
        assertThat(images).noneMatch(this::rowExists).noneMatch(this::fileExists);
    }

    @Test
    void 서버에서_파일만_먼저_지웠어도_줄은_정리되고_나머지도_지운다() throws IOException { // docs/deploy.md의 급히 지우기 (#277)
        List<UUID> images = List.of(upload(me), upload(me));
        images.forEach(this::makeOld);
        Files.delete(uploads.resolve(images.get(0) + ".jpg"));
        Files.delete(uploads.resolve(images.get(0) + "-small.jpg"));

        imageService.deleteUnattached();

        assertThat(images).noneMatch(this::rowExists).noneMatch(this::fileExists);
    }

    @Test
    void 정리하는_사이에_글에_붙은_사진은_지우지_않는다() throws Exception {
        UUID image = upload(me);
        makeOld(image);
        CompletableFuture<Void> cleanup = new CompletableFuture<>();

        Long boardId = transactionTemplate.execute(status -> {
            Long saved = write(me, image);
            cleanup.completeAsync(() -> {
                imageService.deleteUnattached(); // 목록에는 아직 안 붙은 사진으로 보이고, 지울 때 잠금을 기다린다
                return null;
            });
            assertThatThrownBy(() -> cleanup.get(1, TimeUnit.SECONDS)).isInstanceOf(java.util.concurrent.TimeoutException.class);
            return saved;
        });
        cleanup.get(20, TimeUnit.SECONDS);

        assertThat(imagesOf(boardId)).containsExactly(image);
        assertThat(imageService.findFile(image)).exists();
    }

    @Test
    void 지우는_중인_사진은_글에_붙지_않는다() throws Exception {
        UUID image = upload(me);
        makeOld(image);
        CountDownLatch deleting = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        willAnswer(call -> {
            deleting.countDown();
            goOn.await(20, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).given(storage).delete(eq(image));

        CompletableFuture<Void> cleanup = CompletableFuture.runAsync(imageService::deleteUnattached);
        assertThat(deleting.await(20, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Long> writing = CompletableFuture.supplyAsync(() -> write(me, image));
        assertThatThrownBy(() -> writing.get(1, TimeUnit.SECONDS)).isInstanceOf(java.util.concurrent.TimeoutException.class);
        goOn.countDown();
        cleanup.get(20, TimeUnit.SECONDS);

        assertThatThrownBy(() -> writing.get(20, TimeUnit.SECONDS)).cause()
                .extracting("errorCode").isEqualTo(ErrorCode.IMAGE_NOT_ATTACHABLE);
        assertThat(fileExists(image)).isFalse();
    }

    @Test
    void 지운_지_오래돼_완전히_지운_글의_사진도_정리된다() throws IOException {
        UUID image = upload(me);
        Long boardId = write(me, image);
        makeOld(image);
        boardService.deleteBoard(boardId, "pw12", me);
        imageService.deleteUnattached();
        assertThat(fileExists(image)).isTrue(); // 아직 글에 붙어 있다
        jdbc.update("UPDATE board SET deleted_at = ? WHERE board_id = ?", LocalDateTime.now().minusYears(1), boardId);

        boardService.deleteOldSoftDeletedBoards();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board WHERE board_id = ?", Integer.class, boardId)).isZero();
        assertThat(rowExists(image)).isTrue();
        assertNotVisible(image);

        imageService.deleteUnattached();
        assertThat(rowExists(image)).isFalse();
        assertThat(fileExists(image)).isFalse();
    }

    @Test
    void 목록_응답의_JSON에는_사진_필드가_없다() {
        tools.jackson.databind.json.JsonMapper mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        BoardResponseDto dto = new BoardResponseDto(1L, "제목", "본문", 0L, 0L, LocalDateTime.now(), null, 1L, "a", "나");
        assertThat(mapper.writeValueAsString(dto)).doesNotContain("images", "thumbnail");
        assertThat(mapper.writeValueAsString(dto.withImages(List.of()))).contains("\"images\":[]");
    }
}
