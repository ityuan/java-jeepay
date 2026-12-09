package com.jeequan.jeepay.core.model.applyment;

import com.jeequan.jeepay.core.exception.BizException;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.Locale;

/** 不信任文件扩展名或浏览器 MIME；仅解析图片头并限制像素量。 */
public final class ApplymentImages {
    private ApplymentImages() {}
    public static String mediaType(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > 2 * 1024 * 1024) throw new BizException("图片须小于 2MB");
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IllegalArgumentException();
            var reader = readers.next();
            try {
                reader.setInput(stream);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 40_000_000L) throw new IllegalArgumentException();
                return switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                    case "jpeg", "jpg" -> "image/jpeg";
                    case "png" -> "image/png";
                    case "bmp" -> "image/bmp";
                    default -> throw new IllegalArgumentException();
                };
            } finally { reader.dispose(); }
        } catch (Exception e) { throw new BizException("请上传有效的 JPG/PNG/BMP 图片"); }
    }
}
