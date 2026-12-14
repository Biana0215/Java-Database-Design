package hospital.ui.common;

import javax.swing.*;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 全局视觉参数中心：颜色常量、字体工具与 UIManager 主题注入。
 * <p>
 * 在 FlatLightLaf.setup() 之后调用 {@link #apply()}，13 个业务面板无需改代码即可统一换肤。
 */
public final class UiTheme {

    public static final Color NAV = new Color(0x102F3B);
    public static final Color NAV_TEXT = new Color(0xDAE9EE);
    public static final Color NAV_MUTED = new Color(0x91AFBB);
    public static final Color MINT = new Color(0x70E1C6);
    public static final Color BLUE = new Color(0x4178CA);
    public static final Color VIOLET = new Color(0x7861B6);

    // ===== 主色与语义色 =====
    /** 松石青，主色。 */
    public static final Color PRIMARY = new Color(0x007D75);
    /** 主色深色，用于顶部栏与渐变起点。 */
    public static final Color PRIMARY_DARK = new Color(0x075B59);
    /** 主色浅底，用于菜单选中项。 */
    public static final Color PRIMARY_SOFT = new Color(0xE0F5F0);
    /** 成功。 */
    public static final Color SUCCESS = new Color(0x087D63);
    /** 警告。 */
    public static final Color WARNING = new Color(0xA9640B);
    /** 危险。 */
    public static final Color DANGER = new Color(0xBE4554);
    /** 次要文字灰。 */
    public static final Color TEXT_MUTED = new Color(0x607587);
    /** 主要文字色。 */
    public static final Color TEXT_PRIMARY = new Color(0x182F40);

    // ===== 背景与分隔 =====
    /** 窗口背景。 */
    public static final Color BACKGROUND = new Color(0xF2F6F8);
    /** 卡片/表格白底。 */
    public static final Color SURFACE = Color.WHITE;
    /** 分隔线。 */
    public static final Color DIVIDER = new Color(0xE1E9ED);
    /** 表格斑马纹。 */
    public static final Color ZEBRA = new Color(0xFAFCFD);
    /** 表头浅灰底。 */
    public static final Color TABLE_HEADER_BG = new Color(0xF2F7F8);

    private static final String FONT_FAMILY = "微软雅黑";
    private static final String FONT_FAMILY_ALT = "Microsoft YaHei";
    private static final int FONT_SIZE = 14;
    private static final int ARC = 12;
    public static final int ROW_HEIGHT = 42;
    public static final int HEADER_HEIGHT = 38;

    /** 字体族只探测一次。 */
    private static String fontFamily;

    private UiTheme() {
    }

    /**
     * 安装现代浅色主题参数，必须紧跟 FlatLightLaf.setup() 之后调用。
     */
    public static void apply() {
        applyGlobalFont();
        UIManager.put("Label.foreground", color(TEXT_PRIMARY));
        UIManager.put("Button.foreground", color(TEXT_PRIMARY));
        UIManager.put("Button.background", color(SURFACE));
        UIManager.put("Button.borderColor", color(new Color(0xD3DEE3)));
        UIManager.put("Button.hoverBorderColor", color(PRIMARY));
        UIManager.put("Button.hoverBackground", color(PRIMARY_SOFT));
        UIManager.put("Button.minimumWidth", 64);
        UIManager.put("Component.minimumHeight", 32);
        UIManager.put("PasswordField.showRevealButton", true);
        UIManager.put("TabbedPane.underlineColor", color(PRIMARY));
        UIManager.put("TabbedPane.selectedBackground", color(PRIMARY_SOFT));
        UIManager.put("Viewport.background", color(SURFACE));

        // ---- 圆角与焦点 ----
        UIManager.put("Component.arc", ARC);
        UIManager.put("Button.arc", ARC);
        UIManager.put("TextComponent.arc", ARC);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);

        // ---- 边框与强调色 ----
        UIManager.put("Component.accentColor", color(PRIMARY));
        UIManager.put("Component.borderColor", color(DIVIDER));
        UIManager.put("Component.disabledBorderColor", color(new Color(0xE9EDF3)));
        UIManager.put("Component.focusedBorderColor", color(PRIMARY));
        UIManager.put("Component.focusColor", color(PRIMARY_SOFT));

        // ---- 按钮：默认高约 34px ----
        UIManager.put("Button.margin", new Insets(6, 13, 6, 13));
        UIManager.put("Button.default.background", color(PRIMARY));
        UIManager.put("Button.default.foreground", color(Color.WHITE));
        UIManager.put("Button.default.focusColor", color(PRIMARY_DARK));
        UIManager.put("Button.default.borderColor", color(PRIMARY_DARK));
        UIManager.put("Button.default.hoverBackground", color(new Color(0x006D66)));

        // ---- 输入框：默认高约 32px ----
        UIManager.put("TextField.margin", new Insets(6, 10, 6, 10));
        UIManager.put("PasswordField.margin", new Insets(6, 10, 6, 10));
        UIManager.put("TextField.placeholderForeground", color(TEXT_MUTED));
        UIManager.put("Component.placeholderForeground", color(TEXT_MUTED));

        // ---- 表格 ----
        UIManager.put("Table.rowHeight", ROW_HEIGHT);
        UIManager.put("Table.showHorizontalLines", Boolean.TRUE);
        UIManager.put("Table.showVerticalLines", Boolean.FALSE);
        UIManager.put("Table.gridColor", color(DIVIDER));
        UIManager.put("Table.background", color(SURFACE));
        UIManager.put("Table.foreground", color(TEXT_PRIMARY));
        // 主色 15% 叠加白底的实色近似，避免个别 LAF 不支持 alpha 时变成实心深色
        UIManager.put("Table.selectionBackground", color(blend(PRIMARY, SURFACE, 0.15)));
        UIManager.put("Table.selectionForeground", color(TEXT_PRIMARY));
        UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());

        // ---- 表头 ----
        UIManager.put("TableHeader.background", color(TABLE_HEADER_BG));
        UIManager.put("TableHeader.foreground", color(TEXT_PRIMARY));
        UIManager.put("TableHeader.font", fontResource(Font.BOLD, FONT_SIZE));
        UIManager.put("TableHeader.separatorColor", color(DIVIDER));
        UIManager.put("TableHeader.height", HEADER_HEIGHT);
        UIManager.put("TableHeader.cellMargins", new Insets(0, 8, 0, 8));

        // ---- 分组边框标题（各面板的 TitledBorder 统一走这里）----
        UIManager.put("TitledBorder.font", fontResource(Font.BOLD, FONT_SIZE));
        UIManager.put("TitledBorder.titleColor", color(TEXT_PRIMARY));
        UIManager.put("TitledBorder.border",
                BorderFactory.createLineBorder(DIVIDER, 1, true));

        // ---- 面板与弹窗 ----
        UIManager.put("Panel.background", color(SURFACE));
        UIManager.put("OptionPane.background", color(SURFACE));
        UIManager.put("OptionPane.messageFont", font(Font.PLAIN, FONT_SIZE));
        UIManager.put("OptionPane.buttonFont", font(Font.PLAIN, FONT_SIZE));

        // ---- 滚动条与分隔条 ----
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", Boolean.FALSE);
        UIManager.put("ScrollPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPane.dividerSize", 1);
        UIManager.put("SplitPane.background", color(DIVIDER));
    }

    /** 带轻边线的白色工作区。 */
    public static JPanel card(int padding) {
        JPanel panel = new JPanel(new BorderLayout(0,8)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(SURFACE);
                g.fillRoundRect(0,0,getWidth()-1,getHeight()-1,24,24);
                g.setColor(DIVIDER);
                g.drawRoundRect(0,0,getWidth()-1,getHeight()-1,24,24);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(padding,padding,padding,padding));
        return panel;
    }

    public static JPanel workspace(JPanel page) {
        JPanel card=card(14);
        page.setBorder(BorderFactory.createEmptyBorder());
        styleControls(page);
        card.add(page);
        return card;
    }

    private static void styleControls(Container parent) {
        if (parent.getLayout() instanceof FlowLayout flow) {
            parent.setLayout(new ToolbarLayout(flow));
        }
        for (Component component : parent.getComponents()) {
            if (component instanceof JButton button) {
                String text=button.getText();
                if (text == null) continue;
                button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                switch (text) {
                    case "新增", "刷新", "查询", "修改" -> button.setIcon(new Glyph(text,16));
                    case "统计" -> button.setIcon(new Glyph("挂号量统计",16));
                }
                switch (text) {
                    case "查询", "统计", "确认挂号", "确认就诊", "生成排班", "收费" -> {
                        button.setBackground(PRIMARY);
                        button.setForeground(Color.WHITE);
                        button.putClientProperty("FlatLaf.style", "hoverBackground: #006E67; pressedBackground: #075B59; borderColor: #007D75");
                    }
                    case "退号", "停诊" -> button.setForeground(DANGER);
                    case "新增", "查看号源", "单据明细" -> button.setForeground(PRIMARY);
                }
            } else if (component instanceof JPanel || component instanceof JSplitPane || component instanceof JTabbedPane) {
                styleControls((Container)component);
            }
        }
    }

    /** FlowLayout 默认只报一行的高度，窄屏换行后需要为下一行预留空间。 */
    private static final class ToolbarLayout extends FlowLayout {
        ToolbarLayout(FlowLayout flow) {
            super(flow.getAlignment(), flow.getHgap(), flow.getVgap());
        }

        @Override public Dimension preferredLayoutSize(Container target) {
            Dimension size = super.preferredLayoutSize(target);
            Container outer = target;
            while (outer.getWidth() == 0 && outer.getParent() != null) outer = outer.getParent();
            int limit = outer.getWidth();
            if (limit <= 0 || size.width <= limit) return size;
            Insets insets = target.getInsets();
            int available = limit - insets.left - insets.right - 2 * getHgap();
            int width = 0, height = 0, used = insets.top + insets.bottom + 2 * getVgap();
            for (Component child : target.getComponents()) {
                if (!child.isVisible()) continue;
                Dimension d = child.getPreferredSize();
                if (width > 0 && width + d.width > available) {
                    used += height + getVgap();
                    width = height = 0;
                }
                width += d.width + getHgap();
                height = Math.max(height, d.height);
            }
            return new Dimension(limit, used + height);
        }
    }

    /** 标题放在表格上方，不用穿过文字的分组线。 */
    public static javax.swing.border.Border tableTitle(String title) {
        return BorderFactory.createTitledBorder(BorderFactory.createEmptyBorder(5,0,0,0), title,
                javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.ABOVE_TOP,
                font(Font.BOLD,14), TEXT_PRIMARY);
    }

    /**
     * 字体工具：指定字号与是否加粗，字体族固定为微软雅黑。
     */
    public static Font titleFont(int size, boolean bold) {
        return font(bold ? Font.BOLD : Font.PLAIN, size);
    }

    /**
     * 字体工具：指定字重样式与字号。
     */
    public static Font font(int style, int size) {
        return new Font(family(), style, size);
    }

    /**
     * 按比例混合两色，ratio 为 color 占比（0~1）。
     */
    public static Color blend(Color color, Color base, double ratio) {
        double r = Math.max(0, Math.min(1, ratio));
        int red = (int) Math.round(color.getRed() * r + base.getRed() * (1 - r));
        int green = (int) Math.round(color.getGreen() * r + base.getGreen() * (1 - r));
        int blue = (int) Math.round(color.getBlue() * r + base.getBlue() * (1 - r));
        return new Color(red, green, blue);
    }

    /**
     * 把 UIManager 中所有字体类默认值统一换成 14 号微软雅黑；
     * 判断依据是值类型为 Font，这样 OptionPane.messageFont 这类不以 .font 结尾的键也能覆盖。
     */
    private static void applyGlobalFont() {
        FontUIResource base = new FontUIResource(family(), Font.PLAIN, FONT_SIZE);

        // 直接边遍历边 put 会抛并发修改异常，先收集键再统一替换
        List<Object> fontKeys = new ArrayList<>();
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            if (key instanceof String && UIManager.get(key) instanceof Font) {
                fontKeys.add(key);
            }
        }
        for (Object key : fontKeys) {
            UIManager.put(key, base);
        }
    }

    /**
     * 挑选可用字体族：优先微软雅黑，其次 Microsoft YaHei，都没有则沿用系统默认界面字体。
     */
    private static String family() {
        if (fontFamily != null) {
            return fontFamily;
        }
        Set<String> families = new HashSet<>();
        try {
            for (String name : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
                families.add(name);
            }
        } catch (Exception ignored) {
            // 无字体环境时退回默认，不影响启动
        }
        if (families.contains(FONT_FAMILY)) {
            fontFamily = FONT_FAMILY;
        } else if (families.contains(FONT_FAMILY_ALT)) {
            fontFamily = FONT_FAMILY_ALT;
        } else {
            Font base = UIManager.getFont("Label.font");
            fontFamily = base != null ? base.getFamily() : Font.SANS_SERIF;
        }
        return fontFamily;
    }

    private static ColorUIResource color(Color color) {
        return new ColorUIResource(color);
    }

    private static FontUIResource fontResource(int style, int size) {
        return new FontUIResource(family(), style, size);
    }
}
