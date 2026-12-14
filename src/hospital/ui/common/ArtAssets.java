package hospital.ui.common;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 内置视觉素材（classpath:/hospital/assets/）加载与等比裁切绘制；素材缺失时调用方自动回退为纯色。 */
public final class ArtAssets {
    public static final String LOGIN_ART = "login_art.jpg";
    public static final String BANNER_ART = "banner_art.jpg";
    public static final String APP_ICON = "app_icon.png";

    private static final Map<String, BufferedImage> CACHE = new ConcurrentHashMap<>();
    private static final BufferedImage MISSING = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);

    private ArtAssets() {
    }

    public static BufferedImage load(String name) {
        BufferedImage img = CACHE.computeIfAbsent(name, n -> {
            try (InputStream in = ArtAssets.class.getResourceAsStream("/hospital/assets/" + n)) {
                BufferedImage read = in == null ? null : ImageIO.read(in);
                return read == null ? MISSING : read;
            } catch (Exception e) {
                return MISSING;
            }
        });
        return img == MISSING ? null : img;
    }

    /** 等比铺满目标区域（类似 CSS background-size: cover），fx/fy 为裁切焦点 0~1。 */
    public static void paintCover(Graphics2D g, BufferedImage img, int x, int y, int w, int h, double fx, double fy) {
        if (img == null || w <= 0 || h <= 0) return;
        double scale = Math.max((double) w / img.getWidth(), (double) h / img.getHeight());
        int dw = (int) Math.ceil(img.getWidth() * scale);
        int dh = (int) Math.ceil(img.getHeight() * scale);
        int dx = x - (int) ((dw - w) * fx);
        int dy = y - (int) ((dh - h) * fy);
        Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(img, dx, dy, dw, dh, null);
        if (old != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
    }

    /** 窗口图标（多尺寸），素材缺失时返回空列表。 */
    public static List<Image> windowIcons() {
        List<Image> icons = new ArrayList<>();
        BufferedImage src = load(APP_ICON);
        if (src == null) return icons;
        for (int size : new int[]{16, 20, 24, 32, 40, 48, 64, 128}) {
            icons.add(scaled(src, size));
        }
        return icons;
    }

    public static BufferedImage scaled(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return out;
    }
}
