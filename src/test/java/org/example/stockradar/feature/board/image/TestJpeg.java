package org.example.stockradar.feature.board.image;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** 테스트용 사진 파일 */
final class TestJpeg {

    private TestJpeg() {
    }

    static byte[] image(String format, int width, int height) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, bytes);
        return bytes.toByteArray();
    }

    static byte[] jpeg(int width, int height) throws IOException {
        return image("jpg", width, height);
    }

    /** 점점 선명해지는 JPEG (스캔이 여러 번) */
    static byte[] progressive(int width, int height) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.setOutput(output);
            writer.write(null, new IIOImage(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), null, null), param);
        }
        return bytes.toByteArray();
    }

    /** 휴대폰 사진처럼 EXIF(APP1)에 글자를 넣고, 파일 끝에도 다른 내용을 덧붙인다 */
    static byte[] withHiddenText(byte[] jpeg, String text) {
        byte[] exif = ("Exif\0\0" + text).getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(jpeg, 0, 2); // SOI
        bytes.write(0xFF);
        bytes.write(0xE1);
        bytes.write((exif.length + 2) >> 8);
        bytes.write((exif.length + 2) & 0xFF);
        bytes.writeBytes(exif);
        bytes.write(jpeg, 2, jpeg.length - 2);
        bytes.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
        return bytes.toByteArray();
    }

    /** 내용은 그대로 두고 머리 부분(SOF0)에 적힌 가로세로만 바꾼다 */
    static byte[] claiming(byte[] jpeg, int width, int height) {
        byte[] changed = jpeg.clone();
        int sof = indexOf(changed, 0xC0);
        changed[sof + 5] = (byte) (height >> 8);
        changed[sof + 6] = (byte) height;
        changed[sof + 7] = (byte) (width >> 8);
        changed[sof + 8] = (byte) width;
        return changed;
    }

    /** 끝(EOI) 앞에 빈 스캔을 count번 넣는다 */
    static byte[] withEmptyScans(byte[] progressive, int count) {
        byte[] scan = {(byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 63, 63, 0x10};
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(progressive, 0, progressive.length - 2);
        for (int i = 0; i < count; i++) {
            bytes.writeBytes(scan);
        }
        bytes.write(0xFF);
        bytes.write(0xD9);
        return bytes.toByteArray();
    }

    static byte[] half(byte[] file) {
        return Arrays.copyOf(file, file.length / 2);
    }

    private static int indexOf(byte[] jpeg, int marker) {
        for (int i = 2; i < jpeg.length - 1; i++) {
            if (jpeg[i] == (byte) 0xFF && jpeg[i + 1] == (byte) marker) {
                return i;
            }
        }
        throw new IllegalArgumentException("표시가 없습니다: " + marker);
    }
}
