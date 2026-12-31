package org.example.stockradar.feature.board.image;

import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 올라온 JPEG를 풀어서 다시 JPEG로 만든다 (#275, ADR 0029). 화소만 옮기므로 위치 정보와 숨은 내용이 사라진다.
 * 이름이나 Content-Type은 보지 않고 실제 내용으로 판단한다.
 */
@Component
public class JpegRewriter {

    static final int MAX_SIDE = 2000;
    /**
     * JPEG 하나는 그림을 여러 번(스캔)에 나눠 담을 수 있고, 한 번마다 그림 전체를 다시 계산한다.
     * 빈 스캔 500개(5KB)를 넣은 파일을 푸는 데 10초가 걸렸다. 보통은 1번, 점점 선명해지는 JPEG도 10번 안팎이다
     */
    static final int MAX_SCANS = 20;
    /** 목록에 보이는 작은 사진의 긴 쪽 (#338). 화면에서 차지하는 폭(74px)의 세 배쯤이다 */
    static final int SMALL_SIDE = 240;
    private static final float QUALITY = 0.85f;

    /** small: 목록에 쓰는 작은 사진. 원래 작은 사진이면 bytes와 같다 */
    public record Jpeg(byte[] bytes, byte[] small, int width, int height) {
    }

    /** 2000×2000 하나를 푸는 데 30MB쯤 쓴다. 여러 장이 한꺼번에 와도 메모리가 넘치지 않게 한 장씩 한다 */
    public synchronized Jpeg rewrite(InputStreamSource file) throws IOException {
        byte[] uploaded = StreamUtils.copyToByteArray(file.getInputStream());
        if (countScans(uploaded) > MAX_SCANS) {
            throw unreadable();
        }
        BufferedImage image = decode(uploaded);
        if (image == null) {
            throw new BusinessException(ErrorCode.INVALID_IMAGE,
                    "사진은 가로와 세로가 " + MAX_SIDE + "픽셀을 넘을 수 없습니다.");
        }
        byte[] bytes = encode(image);
        BufferedImage small = shrink(image);
        return new Jpeg(bytes, small == image ? bytes : encode(small), image.getWidth(), image.getHeight());
    }

    /** 한 번에 줄이면 거칠어서 절반씩 줄인다. 원래 작으면 그대로 돌려준다 */
    private static BufferedImage shrink(BufferedImage image) {
        double scale = (double) SMALL_SIDE / Math.max(image.getWidth(), image.getHeight());
        if (scale >= 1) {
            return image;
        }
        int width = Math.max((int) Math.round(image.getWidth() * scale), 1);
        int height = Math.max((int) Math.round(image.getHeight() * scale), 1);
        BufferedImage small = image;
        while (small.getWidth() > width || small.getHeight() > height) {
            BufferedImage next = new BufferedImage(Math.max(small.getWidth() / 2, width), Math.max(small.getHeight() / 2, height),
                    BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = next.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(small, 0, 0, next.getWidth(), next.getHeight(), null);
            graphics.dispose();
            small = next;
        }
        return small;
    }

    /** 압축된 화소 안에는 FF DA가 나오지 않으므로(FF 뒤에 00을 넣는다) 이 표시의 수는 스캔 수 이상이다 */
    private static int countScans(byte[] jpeg) {
        int scans = 0;
        for (int i = 0; i + 1 < jpeg.length; i++) {
            if (jpeg[i] == (byte) 0xFF && jpeg[i + 1] == (byte) 0xDA) {
                scans++;
            }
        }
        return scans;
    }

    /** 새 그림에 옮겨 그려 색상표(ICC) 같은 덧붙은 정보도 버린다. 너무 크면 풀지 않고 null */
    private static BufferedImage decode(byte[] uploaded) {
        ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
        AtomicBoolean damaged = new AtomicBoolean();
        try {
            // 임시 파일을 만들지 않고 메모리에서 읽는다. 덧붙은 정보는 읽지 않는다
            reader.setInput(new MemoryCacheImageInputStream(new ByteArrayInputStream(uploaded)), true, true);
            // 잘린 JPEG는 예외 대신 경고만 내고 나머지를 회색으로 채운다
            reader.addIIOReadWarningListener((source, warning) -> damaged.set(true));
            int width = reader.getWidth(0); // 머리 부분만 읽는다
            int height = reader.getHeight(0);
            if (width > MAX_SIDE || height > MAX_SIDE) {
                return null;
            }
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.drawImage(reader.read(0), 0, 0, null);
            graphics.dispose();
            if (!damaged.get()) {
                return image;
            }
        } catch (IOException | RuntimeException e) {
            // 망가진 파일은 IIOException 말고도 색상 변환(CMMException)이나 배열 범위 오류로 끝날 수 있다. 모두 읽지 못한 파일이다
            throw unreadable();
        } finally {
            reader.dispose();
        }
        throw unreadable();
    }

    private static byte[] encode(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static BusinessException unreadable() {
        return new BusinessException(ErrorCode.INVALID_IMAGE);
    }
}
