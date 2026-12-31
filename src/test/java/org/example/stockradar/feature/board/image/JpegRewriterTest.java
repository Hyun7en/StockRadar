package org.example.stockradar.feature.board.image;

import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ByteArrayResource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 올라온 파일을 읽어 다시 JPEG로 만드는 일 (#275, ADR 0029) */
class JpegRewriterTest {

    private final JpegRewriter rewriter = new JpegRewriter();

    private JpegRewriter.Jpeg rewrite(byte[] file) throws IOException {
        return rewriter.rewrite(new ByteArrayResource(file));
    }

    @Test
    void 위치_정보와_파일_끝에_덧붙인_내용은_남지_않고_크기는_그대로다() throws IOException {
        byte[] uploaded = TestJpeg.withHiddenText(TestJpeg.jpeg(160, 120), "GPS 37.5665 126.9780");
        assertThat(new String(uploaded, StandardCharsets.ISO_8859_1)).contains("Exif", "GPS 37.5665");

        JpegRewriter.Jpeg saved = rewrite(uploaded);

        assertThat(new String(saved.bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "GPS", "37.5665");
        assertThat(saved.width()).isEqualTo(160);
        assertThat(saved.height()).isEqualTo(120);
        BufferedImage reread = ImageIO.read(new ByteArrayInputStream(saved.bytes()));
        assertThat(reread.getWidth()).isEqualTo(160);
        assertThat(reread.getHeight()).isEqualTo(120);
    }

    @ParameterizedTest(name = "{0}x{1} -> {2}x{3}")
    @CsvSource({"2000, 1500, 240, 180", "1067, 1600, 160, 240", "241, 100, 240, 100", "2000, 3, 240, 1"})
    void 목록에_쓰는_작은_사진은_긴_쪽을_240으로_줄인다(int width, int height, int smallWidth, int smallHeight) throws IOException {
        JpegRewriter.Jpeg saved = rewrite(TestJpeg.jpeg(width, height));

        BufferedImage small = ImageIO.read(new ByteArrayInputStream(saved.small()));
        assertThat(small.getWidth()).isEqualTo(smallWidth);
        assertThat(small.getHeight()).isEqualTo(smallHeight);
        assertThat(saved.width()).isEqualTo(width);
    }

    @Test
    void 원래_작은_사진은_늘리지_않는다() throws IOException {
        JpegRewriter.Jpeg saved = rewrite(TestJpeg.jpeg(240, 100));
        assertThat(saved.small()).isEqualTo(saved.bytes());
    }

    @Test
    void 가장_큰_크기와_점점_선명해지는_JPEG도_받는다() throws IOException {
        assertThat(rewrite(TestJpeg.jpeg(2000, 2000)).width()).isEqualTo(2000);
        assertThat(rewrite(TestJpeg.progressive(300, 200)).height()).isEqualTo(200);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadable")
    void JPEG가_아니거나_망가진_파일은_이유와_함께_거절한다(String name, byte[] file) {
        assertThatThrownBy(() -> rewrite(file))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE))
                .hasMessageContaining("읽지 못했습니다");
    }

    static Stream<Arguments> unreadable() throws IOException {
        byte[] jpeg = TestJpeg.jpeg(300, 200);
        byte[] cutWithEnd = TestJpeg.half(jpeg);
        cutWithEnd[cutWithEnd.length - 2] = (byte) 0xFF;
        cutWithEnd[cutWithEnd.length - 1] = (byte) 0xD9;
        return Stream.of(
                Arguments.of("빈 파일", new byte[0]),
                Arguments.of("PNG", TestJpeg.image("png", 30, 20)),
                Arguments.of("SVG", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("HTML", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("JPEG처럼 시작하는 HTML", "\u00FF\u00D8\u00FF<html>".getBytes(StandardCharsets.ISO_8859_1)),
                Arguments.of("반만 온 JPEG", TestJpeg.half(jpeg)),
                Arguments.of("끝 표시만 있는 반쪽 JPEG", cutWithEnd),
                Arguments.of("높이가 0", TestJpeg.claiming(jpeg, 300, 0)));
    }

    @Test
    void 가로세로가_2000을_넘으면_풀기_전에_거절한다() throws IOException {
        byte[] small = TestJpeg.jpeg(30, 20);
        for (byte[] file : new byte[][]{TestJpeg.jpeg(2001, 10), TestJpeg.jpeg(10, 2001), TestJpeg.claiming(small, 65_000, 65_000)}) {
            assertThatThrownBy(() -> rewrite(file))
                    .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE))
                    .hasMessageContaining("2000픽셀");
        }
    }

    @Test
    @Timeout(5) // 막지 않으면 몇 분 걸린다
    void 작은_파일로_서버를_오래_붙잡는_JPEG는_풀지_않는다() throws IOException {
        byte[] file = TestJpeg.withEmptyScans(TestJpeg.progressive(2000, 2000), 20_000);
        assertThat(file.length).isLessThan(1024 * 1024);

        assertThatThrownBy(() -> rewrite(file)).isInstanceOf(BusinessException.class);
    }
}
