package hospital.ui.common;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 现代云端医疗 Bento 视觉设计系统（Light Airy Medical SaaS）：
 * - 通透浅雾蓝画布 (#F1F5FB) + 悬浮纯白 Bento 圆角卡片 + 细腻冷蓝环境阴影；
 * - 浅色现代侧栏（彻底告别旧版沉闷暗绿侧栏）+ 医疗钴蓝主色 (#2563EB) + 柔和语义胶囊；
 * - 统一 8px 栅格、高可读性字阶与等宽数字。
 */
public final class UiTheme {

    // ===== 浅色侧栏与品牌色 =====
    public static final Color NAV = Color.WHITE;
    public static final Color NAV_TEXT = new Color(0x475569);
    public static final Color NAV_MUTED = new Color(0x94A3B8);
    public static final Color MINT = new Color(0x38BDF8);

    // ===== 主色与语义色 =====
    public static final Color PRIMARY = new Color(0x2563EB);
    public static final Color PRIMARY_DARK = new Color(0x1D4ED8);
    public static final Color PRIMARY_SOFT = new Color(0xEFF6FF);
    public static final Color SKY = new Color(0x0EA5E9);
    public static final Color BLUE = new Color(0x2563EB);
    public static final Color VIOLET = new Color(0x7C3AED);
    public static final Color SUCCESS = new Color(0x059669);
    public static final Color WARNING = new Color(0xD97706);
    public static final Color DANGER = new Color(0xDC2626);

    // ===== 文字三级灰阶 =====
    public static final Color TEXT_PRIMARY = new Color(0x0F172A);
    public static final Color TEXT_MUTED = new Color(0x64748B);
    public static final Color TEXT_TERTIARY = new Color(0x94A3B8);

    // ===== 画布、卡片与分隔 =====
    public static final Color BACKGROUND = new Color(0xF1F5FB);
    public static final Color SURFACE = Color.WHITE;
    public static final Color SURFACE_TINT = new Color(0xF8FAFD);
    public static final Color BORDER = new Color(0xE4ECF5);
    public static final Color DIVIDER = new Color(0xEEF3F9);
    public static final Color ZEBRA = Color.WHITE;
    public static final Color HOVER_ROW = new Color(0xF4F8FF);
    public static final Color TABLE_HEADER_BG = new Color(0xF7F9FC);
    public static final Color CONTROL_BORDER = new Color(0xDCE4F0);

    private static final String FONT_FAMILY = "微软雅黑";
    private static final String FONT_FAMILY_ALT = "Microsoft YaHei";
    private static final int FONT_SIZE = 13;
    public static final int RADIUS_CARD = 18;
    public static final int RADIUS_CONTROL = 10;
    public static final int ROW_HEIGHT = 48;
    public static final int HEADER_HEIGHT = 40;

    private static String fontFamily;
    private static String numberFamily;
    private static boolean darkMode;

    private UiTheme() {
    }

    public static boolean isDark() { return darkMode; }
    public static Color bg() { return darkMode ? new Color(0x0B1120) : BACKGROUND; }
    public static Color surface() { return darkMode ? new Color(0x162032) : SURFACE; }
    public static Color surfaceTint() { return darkMode ? new Color(0x1E293B) : SURFACE_TINT; }
    public static Color borderColor() { return darkMode ? new Color(0x283548) : BORDER; }
    public static Color dividerColor() { return darkMode ? new Color(0x1E293B) : DIVIDER; }
    public static Color hoverRow() { return darkMode ? new Color(0x1E2D45) : HOVER_ROW; }
    public static Color tableHeaderBg() { return darkMode ? new Color(0x1A2538) : TABLE_HEADER_BG; }
    public static Color textPrimary() { return darkMode ? new Color(0xF1F5F9) : TEXT_PRIMARY; }
    public static Color textMuted() { return darkMode ? new Color(0x94A3B8) : TEXT_MUTED; }
    public static Color textTertiary() { return darkMode ? new Color(0x64748B) : TEXT_TERTIARY; }
    public static Color primarySoft() { return darkMode ? new Color(0x1E3A5F) : PRIMARY_SOFT; }

    /** 一键热切换 FlatMac 浅色 / 暗黑模式，并刷新全部窗口组件树。 */
    public static void toggleDarkMode(Window anchor) {
        darkMode = !darkMode;
        if (darkMode) {
            FlatMacDarkLaf.setup();
        } else {
            FlatMacLightLaf.setup();
        }
        apply();
        for (Window w : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(w);
            w.repaint();
        }
        if (anchor != null) anchor.repaint();
    }

    public static void apply() {
        applyGlobalFont();
        Color surf = surface();
        Color txt = textPrimary();
        Color muted = textMuted();
        Color bdr = borderColor();
        Color div = dividerColor();
        Color soft = primarySoft();
        UIManager.put("Panel.background", color(surf));
        UIManager.put("Label.foreground", color(txt));
        UIManager.put("Viewport.background", color(surf));
        UIManager.put("TitlePane.background", color(darkMode ? new Color(0x0F172A) : SURFACE));
        UIManager.put("TitlePane.foreground", color(txt));
        UIManager.put("TitlePane.inactiveBackground", color(darkMode ? new Color(0x0F172A) : SURFACE));
        UIManager.put("TitlePane.borderColor", color(bdr));

        // 圆角与现代焦点环
        UIManager.put("Component.arc", RADIUS_CONTROL);
        UIManager.put("Button.arc", RADIUS_CONTROL);
        UIManager.put("TextComponent.arc", RADIUS_CONTROL);
        UIManager.put("ComboBox.arc", RADIUS_CONTROL);
        UIManager.put("Spinner.arc", RADIUS_CONTROL);
        UIManager.put("CheckBox.arc", 5);
        UIManager.put("Component.focusWidth", 2);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("Component.minimumHeight", 34);
        UIManager.put("Component.accentColor", color(PRIMARY));
        UIManager.put("Component.borderColor", color(darkMode ? new Color(0x334155) : CONTROL_BORDER));
        UIManager.put("Component.disabledBorderColor", color(div));
        UIManager.put("Component.focusedBorderColor", color(PRIMARY));
        UIManager.put("Component.focusColor", color(darkMode ? new Color(0x1D4ED8) : new Color(0xBFDBFE)));

        // 按钮
        UIManager.put("Button.background", color(surf));
        UIManager.put("Button.foreground", color(txt));
        UIManager.put("Button.borderColor", color(darkMode ? new Color(0x334155) : CONTROL_BORDER));
        UIManager.put("Button.hoverBorderColor", color(new Color(0x60A5FA)));
        UIManager.put("Button.hoverBackground", color(soft));
        UIManager.put("Button.pressedBackground", color(darkMode ? new Color(0x1E40AF) : new Color(0xDBEAFE)));
        UIManager.put("Button.focusedBorderColor", color(PRIMARY));
        UIManager.put("Button.margin", new Insets(7, 15, 7, 15));
        UIManager.put("Button.minimumWidth", 68);
        UIManager.put("Button.default.background", color(PRIMARY));
        UIManager.put("Button.default.foreground", color(Color.WHITE));
        UIManager.put("Button.default.borderColor", color(PRIMARY));
        UIManager.put("Button.default.hoverBackground", color(PRIMARY_DARK));
        UIManager.put("Button.default.focusColor", color(new Color(0xBFDBFE)));
        UIManager.put("Button.toolbar.hoverBackground", color(soft));
        UIManager.put("Button.toolbar.pressedBackground", color(darkMode ? new Color(0x1E40AF) : new Color(0xDBEAFE)));

        // 输入框
        UIManager.put("TextField.margin", new Insets(6, 11, 6, 11));
        UIManager.put("PasswordField.margin", new Insets(6, 11, 6, 11));
        UIManager.put("PasswordField.showRevealButton", true);
        UIManager.put("TextField.placeholderForeground", color(textTertiary()));
        UIManager.put("Component.placeholderForeground", color(textTertiary()));
        UIManager.put("ComboBox.buttonBackground", color(surf));
        UIManager.put("ComboBox.buttonArrowColor", color(muted));
        UIManager.put("Spinner.buttonArrowColor", color(muted));

        // 表格
        UIManager.put("Table.rowHeight", ROW_HEIGHT);
        UIManager.put("Table.showHorizontalLines", Boolean.TRUE);
        UIManager.put("Table.showVerticalLines", Boolean.FALSE);
        UIManager.put("Table.gridColor", color(div));
        UIManager.put("Table.background", color(surf));
        UIManager.put("Table.foreground", color(txt));
        UIManager.put("Table.selectionBackground", color(soft));
        UIManager.put("Table.selectionForeground", color(txt));
        UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());
        UIManager.put("TableHeader.background", color(tableHeaderBg()));
        UIManager.put("TableHeader.foreground", color(muted));
        UIManager.put("TableHeader.separatorColor", color(tableHeaderBg()));
        UIManager.put("TableHeader.bottomSeparatorColor", color(bdr));
        UIManager.put("TableHeader.height", HEADER_HEIGHT);

        // 选项卡
        UIManager.put("TabbedPane.underlineColor", color(PRIMARY));
        UIManager.put("TabbedPane.inactiveUnderlineColor", color(bdr));
        UIManager.put("TabbedPane.selectedBackground", color(soft));
        UIManager.put("TabbedPane.hoverColor", color(surfaceTint()));
        UIManager.put("TabbedPane.selectedForeground", color(darkMode ? new Color(0x60A5FA) : PRIMARY));
        UIManager.put("TabbedPane.foreground", color(muted));
        UIManager.put("TabbedPane.tabHeight", 40);
        UIManager.put("TabbedPane.tabArc", 10);
        UIManager.put("TabbedPane.contentAreaColor", color(bdr));
        UIManager.put("TabbedPane.background", color(surf));

        // 弹窗与提示
        UIManager.put("TitledBorder.titleColor", color(txt));
        UIManager.put("TitledBorder.border", BorderFactory.createLineBorder(bdr, 1, true));
        UIManager.put("OptionPane.background", color(surf));
        UIManager.put("OptionPane.messageFont", font(Font.PLAIN, 14));
        UIManager.put("OptionPane.buttonFont", font(Font.PLAIN, 13));
        UIManager.put("ToolTip.background", color(new Color(0x0F172A)));
        UIManager.put("ToolTip.foreground", color(Color.WHITE));
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(6, 10, 6, 10));

        // 滚动条与分隔条
        UIManager.put("ScrollBar.width", 8);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.thumb", color(darkMode ? new Color(0x334155) : new Color(0xCBD5E1)));
        UIManager.put("ScrollBar.hoverThumbColor", color(darkMode ? new Color(0x475569) : new Color(0x94A3B8)));
        UIManager.put("ScrollBar.track", color(surf));
        UIManager.put("ScrollBar.showButtons", Boolean.FALSE);
        UIManager.put("ScrollPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPane.dividerSize", 14);
        UIManager.put("SplitPane.background", color(bg()));
    }

    /** 悬浮 Bento 卡片：自动适配浅色/暗黑模式。 */
    public static JPanel card(int padding) {
        return card(padding, RADIUS_CARD);
    }

    public static JPanel card(int padding, int radius) {
        final int shadow = 4;
        JPanel panel = new JPanel(new BorderLayout(0, 12)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), h = getHeight();
                if (!darkMode) {
                    for (int i = shadow; i >= 1; i--) {
                        int alpha = (shadow - i + 1) * 4;
                        g.setColor(new Color(15, 23, 42, alpha));
                        g.fill(new RoundRectangle2D.Double(shadow - i, shadow - i + 2,
                                w - 2 * (shadow - i) - 1, h - 2 * (shadow - i) - 2,
                                radius + i, radius + i));
                    }
                }
                g.setColor(surface());
                g.fill(new RoundRectangle2D.Double(shadow, shadow - 1,
                        w - 2 * shadow - 1, h - 2 * shadow - 1, radius, radius));
                g.setColor(borderColor());
                g.draw(new RoundRectangle2D.Double(shadow, shadow - 1,
                        w - 2 * shadow - 1, h - 2 * shadow - 1, radius, radius));
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(padding + shadow - 1, padding + shadow,
                padding + shadow + 1, padding + shadow));
        return panel;
    }

    /** 圆角工具栏容器，自动适配浅色/暗黑模式。 */
    public static JPanel toolbarSurface(JPanel inner) {
        JPanel wrap = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(surfaceTint());
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.setColor(borderColor());
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.dispose();
            }
        };
        wrap.setOpaque(false);
        wrap.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        inner.setOpaque(false);
        wrap.add(inner, BorderLayout.CENTER);
        return wrap;
    }

    /** 业务页统一外壳：如果页面自带 Bento 多卡布局（clientProperty="hospital.bento"）则直接透明呈现，否则套悬浮白卡。 */
    public static JPanel workspace(JPanel page) {
        if (Boolean.TRUE.equals(page.getClientProperty("hospital.bento"))) {
            page.setOpaque(false);
            styleControls(page);
            return page;
        }
        JPanel card = card(18);
        page.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        page.setOpaque(false);
        if (page.getLayout() instanceof BorderLayout bl) {
            Component north = bl.getLayoutComponent(BorderLayout.NORTH);
            if (north instanceof JPanel bar && bar.getLayout() instanceof FlowLayout) {
                page.remove(bar);
                page.add(toolbarSurface(bar), BorderLayout.NORTH);
            }
        }
        styleControls(page);
        card.add(page, BorderLayout.CENTER);
        return card;
    }

    public static void styleControls(Container parent) {
        if (parent.getLayout() instanceof FlowLayout flow && !(parent instanceof PaginationBar)
                && !(parent.getLayout() instanceof ToolbarLayout)) {
            parent.setLayout(new ToolbarLayout(flow));
        }
        for (Component component : parent.getComponents()) {
            if (component instanceof JButton button) {
                styleButton(button);
            } else if (component instanceof PaginationBar bar) {
                styleButtonsOnly(bar);
            } else if (component instanceof JLabel label && parent.getLayout() instanceof FlowLayout
                    && label.getForeground() != null && label.getForeground().equals(UIManager.getColor("Label.foreground"))) {
                label.setForeground(TEXT_MUTED);
            } else if (component instanceof JCheckBox box) {
                box.setOpaque(false);
                box.setForeground(TEXT_MUTED);
            } else if (component instanceof JPanel panel) {
                if (panel.getBackground() == null || SURFACE.equals(panel.getBackground())
                        || panel.getBackground() instanceof ColorUIResource) {
                    panel.setOpaque(false);
                }
                styleControls(panel);
            } else if (component instanceof JSplitPane || component instanceof JTabbedPane) {
                styleControls((Container) component);
            } else if (component instanceof JScrollPane sp && sp.getViewport() != null) {
                sp.getViewport().setBackground(SURFACE);
            }
        }
    }

    private static void styleButtonsOnly(Container parent) {
        for (Component component : parent.getComponents()) {
            if (component instanceof JButton button) {
                styleButton(button);
            } else if (component instanceof Container c) {
                styleButtonsOnly(c);
            }
        }
    }

    private static final Set<String> PRIMARY_ACTIONS = Set.of("统计", "确认挂号", "确认就诊", "标记已就诊",
            "生成排班", "收费", "办理收费", "确定", "保存", "确定生成", "提交注册", "确认修改", "验证并保存", "新增", "新建患者", "新增用户");
    private static final Set<String> SOFT_ACCENT_ACTIONS = Set.of("查询", "查看号源", "单据明细", "导出 CSV", "停诊待处理", "测试连接");
    private static final Set<String> DANGER_ACTIONS = Set.of("退号", "办理退号", "停诊", "办理停诊", "删除", "禁用");

    public static void styleButton(JButton button) {
        String text = button.getText();
        if (text == null || text.isBlank()) return;
        if (button.getClientProperty("hospital.styled") != null) return;
        button.putClientProperty("hospital.styled", Boolean.TRUE);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setFont(titleFont(13, PRIMARY_ACTIONS.contains(text)));
        if (PRIMARY_ACTIONS.contains(text)) {
            button.setBackground(PRIMARY);
            button.setForeground(Color.WHITE);
            button.putClientProperty("FlatLaf.style",
                    "arc: 10; borderWidth: 0; focusWidth: 0; hoverBackground: #1D4ED8; pressedBackground: #1E40AF; disabledBackground: #CBD5E1");
        } else if (DANGER_ACTIONS.contains(text)) {
            button.setBackground(new Color(0xFEF2F2));
            button.setForeground(DANGER);
            button.putClientProperty("FlatLaf.style",
                    "arc: 10; borderColor: #FECACA; hoverBorderColor: #F87171; hoverBackground: #FEE2E2; pressedBackground: #FECACA");
        } else if (SOFT_ACCENT_ACTIONS.contains(text)) {
            button.setBackground(PRIMARY_SOFT);
            button.setForeground(PRIMARY_DARK);
            button.putClientProperty("FlatLaf.style",
                    "arc: 10; borderColor: #BFDBFE; hoverBorderColor: #3B82F6; hoverBackground: #DBEAFE");
        } else {
            button.setBackground(SURFACE);
            button.setForeground(TEXT_PRIMARY);
            button.putClientProperty("FlatLaf.style",
                    "arc: 10; borderColor: #DCE4F0; hoverBorderColor: #93C5FD; hoverBackground: #F8FAFC");
        }
        if (button.getIcon() instanceof Glyph) {
            button.setIcon(null);
        }
    }

    private static final class ToolbarLayout extends FlowLayout {
        ToolbarLayout(FlowLayout flow) {
            super(flow.getAlignment(), Math.max(flow.getHgap(), 8), flow.getVgap());
        }

        @Override
        public Dimension preferredLayoutSize(Container target) {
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

    /** 区块标题：蓝色圆点 + 14px 粗体标题，下方一条轻分隔线。 */
    public static Border tableTitle(String title) {
        return new SectionBorder(title);
    }

    private static final class SectionBorder implements Border {
        private static final int TITLE_H = 36;
        private final String title;

        SectionBorder(String title) {
            this.title = title == null ? "" : title;
        }

        @Override
        public void paintBorder(Component c, Graphics graphics, int x, int y, int width, int height) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(PRIMARY);
            g.fillRoundRect(x, y + 10, 4, 14, 4, 4);
            g.setFont(titleFont(14, true));
            g.setColor(TEXT_PRIMARY);
            g.drawString(title, x + 12, y + 22);
            g.setColor(DIVIDER);
            g.fillRect(x, y + TITLE_H - 1, width, 1);
            g.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(TITLE_H, 0, 0, 0);
        }

        @Override
        public boolean isBorderOpaque() {
            return false;
        }
    }

    /** 浅底深字圆角胶囊标签。 */
    public static JLabel pill(String text, Color fg, Color bg) {
        JLabel label = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(bg);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        label.setOpaque(false);
        label.setForeground(fg);
        label.setFont(titleFont(12, true));
        label.setBorder(BorderFactory.createEmptyBorder(4, 11, 4, 11));
        return label;
    }

    /** 状态标签配色：返回 {文字色, 底色}。 */
    public static Color[] statusColors(String status) {
        return switch (status == null ? "" : status) {
            case "正常", "可挂", "启用", "已收费", "在职", "已就诊" -> new Color[]{SUCCESS, new Color(0xECFDF5)};
            case "已挂号", "已挂", "待就诊" -> new Color[]{PRIMARY, new Color(0xEFF6FF)};
            case "停诊", "离职", "禁用" -> new Color[]{DANGER, new Color(0xFEF2F2)};
            case "未收费", "待收费", "停诊待退", "待审核" -> new Color[]{WARNING, new Color(0xFFFBEB)};
            default -> new Color[]{TEXT_MUTED, new Color(0xF1F5F9)};
        };
    }

    public static Font titleFont(int size, boolean bold) {
        return font(bold ? Font.BOLD : Font.PLAIN, size);
    }

    public static Font font(int style, int size) {
        return new Font(family(), style, size);
    }

    public static Font numberFont(int size) {
        return numberFont(size, true);
    }

    public static Font numberFont(int size, boolean semibold) {
        if (numberFamily == null) {
            Set<String> families = availableFamilies();
            if (families.contains("Segoe UI Semibold")) numberFamily = "Segoe UI Semibold";
            else if (families.contains("Segoe UI")) numberFamily = "Segoe UI";
            else numberFamily = family();
        }
        if (!semibold) {
            return new Font("Segoe UI Semibold".equals(numberFamily) ? "Segoe UI" : numberFamily, Font.PLAIN, size);
        }
        return new Font(numberFamily, "Segoe UI Semibold".equals(numberFamily) ? Font.PLAIN : Font.BOLD, size);
    }

    public static Color blend(Color color, Color base, double ratio) {
        double r = Math.max(0, Math.min(1, ratio));
        int red = (int) Math.round(color.getRed() * r + base.getRed() * (1 - r));
        int green = (int) Math.round(color.getGreen() * r + base.getGreen() * (1 - r));
        int blue = (int) Math.round(color.getBlue() * r + base.getBlue() * (1 - r));
        return new Color(red, green, blue);
    }

    private static void applyGlobalFont() {
        FontUIResource base = new FontUIResource(family(), Font.PLAIN, FONT_SIZE);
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

    private static Set<String> availableFamilies() {
        Set<String> families = new HashSet<>();
        try {
            for (String name : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
                families.add(name);
            }
        } catch (Exception ignored) {
        }
        return families;
    }

    private static String family() {
        if (fontFamily != null) {
            return fontFamily;
        }
        Set<String> families = availableFamilies();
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
}
