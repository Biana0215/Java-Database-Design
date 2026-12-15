package hospital.ui;

import hospital.entity.SysUser;
import hospital.service.DatabaseConfigService;
import hospital.ui.common.ArtAssets;
import hospital.ui.common.Glyph;
import hospital.ui.common.UiTheme;
import hospital.ui.module.*;
import hospital.util.DBUtil;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 现代浅色云端医疗主框架：
 * 纯白通透侧栏（软蓝选中胶囊 + 左侧蓝色指示条）+ 浅雾蓝 Bento 画布 + 胶囊状态顶栏。
 */
public class MainFrame extends JFrame {
    private static final String ROLE_ADMIN = "管理员";
    private static final String ROLE_REGISTRAR = "挂号员";
    private static final String ROLE_PATIENT = "患者";
    private static final String ROLE_DOCTOR = "医生";
    private static final String OVERVIEW = "门诊概览";
    private record MenuItem(String group, String name) {}

    private final CardLayout cards = new CardLayout();
    private final JPanel pages = new JPanel(cards);
    private final Map<String, JToggleButton> links = new LinkedHashMap<>();
    private final Map<String, JPanel> panelMap = new LinkedHashMap<>();
    private final JLabel groupChip = new JLabel();
    private final JLabel title = new JLabel();
    private final JLabel dateLabel = new JLabel();
    private OverviewPanel overview;

    public MainFrame(SysUser user) {
        super("智慧门诊 · 医院挂号系统");
        setIconImages(ArtAssets.windowIcons());
        if (user != null && !Session.isLoggedIn()) Session.setCurrentUser(user);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        List<MenuItem> items = buildMenu(Session.getRole());

        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar(items), BorderLayout.WEST);

        JPanel canvas = new JPanel(new BorderLayout(0, 16)) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(UiTheme.bg());
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        canvas.setOpaque(false);
        canvas.setBorder(BorderFactory.createEmptyBorder(18, 28, 22, 28));
        canvas.add(header(), BorderLayout.NORTH);
        pages.setOpaque(false);
        canvas.add(pages, BorderLayout.CENTER);
        root.add(canvas, BorderLayout.CENTER);
        setContentPane(root);

        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(Math.min(1040, screen.width), Math.min(660, screen.height)));
        setSize(Math.min(1440, screen.width), Math.min(900, screen.height));
        setLocationRelativeTo(null);
        if (screen.height < 1000) {
            setExtendedState(MAXIMIZED_BOTH);
        }
        if (!items.isEmpty()) showModule(items.getFirst());
    }

    private JPanel sidebar(List<MenuItem> items) {
        JPanel rail = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(UiTheme.surface());
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(UiTheme.borderColor());
                g.fillRect(getWidth() - 1, 0, 1, getHeight());
            }
        };
        rail.setPreferredSize(new Dimension(228, 0));
        rail.setOpaque(false);

        JPanel brand = new JPanel(new BorderLayout(11, 0));
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createEmptyBorder(20, 20, 18, 16));
        brand.add(new LogoMark(34), BorderLayout.WEST);

        JPanel brandText = new JPanel(new GridLayout(2, 1, 0, 1));
        brandText.setOpaque(false);
        JLabel name = new JLabel("智慧门诊");
        name.setForeground(UiTheme.TEXT_PRIMARY);
        name.setFont(UiTheme.titleFont(16, true));
        JLabel sub = new JLabel("Cloud HIS · v2.0");
        sub.setForeground(UiTheme.TEXT_TERTIARY);
        sub.setFont(UiTheme.numberFont(11, false));
        brandText.add(name);
        brandText.add(sub);
        brand.add(brandText, BorderLayout.CENTER);
        rail.add(brand, BorderLayout.NORTH);

        JPanel nav = new JPanel();
        nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
        nav.setBackground(UiTheme.SURFACE);
        nav.setBorder(BorderFactory.createEmptyBorder(4, 12, 12, 12));
        ButtonGroup group = new ButtonGroup();
        String last = "";
        for (MenuItem item : items) {
            if (!last.equals(item.group)) {
                JLabel label = new JLabel(item.group);
                label.setForeground(UiTheme.TEXT_TERTIARY);
                label.setFont(UiTheme.titleFont(11, true));
                label.setBorder(BorderFactory.createEmptyBorder(last.isEmpty() ? 0 : 9, 12, 3, 0));
                label.setAlignmentX(0);
                nav.add(label);
            }
            last = item.group;
            NavButton link = new NavButton(item.name, new Glyph(item.name, 15));
            link.addActionListener(e -> showModule(item));
            group.add(link);
            links.put(item.name, link);
            nav.add(link);
            nav.add(Box.createVerticalStrut(1));
        }

        JScrollPane scroll = new JScrollPane(nav, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        nav.setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(28);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(5, 0));
        rail.add(scroll, BorderLayout.CENTER);

        rail.add(profileCard(), BorderLayout.SOUTH);
        return rail;
    }

    private JPanel profileCard() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.DIVIDER),
                BorderFactory.createEmptyBorder(12, 14, 14, 14)));

        JPanel card = new JPanel(new BorderLayout(10, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiTheme.SURFACE_TINT);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.setColor(UiTheme.BORDER);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(9, 11, 9, 11));

        SysUser current = Session.getCurrentUser();
        String userText = current == null ? "未登录" : current.getUsername();
        String roleStr = Session.getRole();
        Color avatarBg = switch (roleStr) {
            case ROLE_ADMIN -> UiTheme.PRIMARY;
            case ROLE_REGISTRAR -> UiTheme.SKY;
            case ROLE_DOCTOR -> UiTheme.VIOLET;
            case ROLE_PATIENT -> UiTheme.SUCCESS;
            default -> UiTheme.PRIMARY;
        };
        String initial = userText.isEmpty() ? "U" : userText.substring(0, 1).toUpperCase(Locale.ROOT);
        JComponent avatar = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(34, 34); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int y = (getHeight() - 34) / 2;
                g.setColor(avatarBg);
                g.fillOval(0, y, 34, 34);
                g.setColor(Color.WHITE);
                g.setFont(UiTheme.numberFont(14));
                FontMetrics fm = g.getFontMetrics();
                g.drawString(initial, (34 - fm.stringWidth(initial)) / 2, y + (34 + fm.getAscent() - fm.getDescent()) / 2);
                g.dispose();
            }
        };
        card.add(avatar, BorderLayout.WEST);

        JPanel info = new JPanel(new GridLayout(2, 1, 0, 1));
        info.setOpaque(false);
        JLabel name = new JLabel(userText);
        name.putClientProperty("html.disable", true);
        name.setForeground(UiTheme.TEXT_PRIMARY);
        name.setFont(UiTheme.titleFont(13, true));
        String roleText = ROLE_REGISTRAR.equals(roleStr) ? "院内代办" : roleStr;
        if (current != null && current.getDoctorName() != null && !current.getDoctorName().isBlank()) {
            roleText = roleText + " · " + current.getDoctorName();
        }
        JLabel role = new JLabel(roleText);
        role.setForeground(UiTheme.TEXT_MUTED);
        role.setFont(UiTheme.font(Font.PLAIN, 11));
        info.add(name);
        info.add(role);
        card.add(info, BorderLayout.CENTER);
        wrap.add(card, BorderLayout.CENTER);
        return wrap;
    }

    private JPanel header() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        left.setOpaque(false);

        groupChip.setFont(UiTheme.titleFont(12, true));
        groupChip.setForeground(UiTheme.PRIMARY);
        groupChip.setBorder(BorderFactory.createEmptyBorder(4, 11, 4, 11));
        JPanel chipWrap = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiTheme.PRIMARY_SOFT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g.dispose();
            }
        };
        chipWrap.setOpaque(false);
        chipWrap.add(groupChip);
        left.add(chipWrap);

        title.setFont(UiTheme.titleFont(21, true));
        title.setForeground(UiTheme.TEXT_PRIMARY);
        left.add(title);

        dateLabel.setFont(UiTheme.font(Font.PLAIN, 12));
        dateLabel.setForeground(UiTheme.TEXT_TERTIARY);
        dateLabel.setBorder(BorderFactory.createEmptyBorder(4, 6, 0, 0));
        left.add(dateLabel);
        header.add(left, BorderLayout.WEST);

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        tools.setOpaque(false);
        if (DatabaseConfigService.isAdmin(Session.getCurrentUser())) {
            tools.add(dbPill());
            tools.add(actionPill("数据库配置", () -> AccountDialog.configure(this)));
        }
        tools.add(actionPill("修改密码", () -> AccountDialog.changePassword(this, this::logout)));
        tools.add(actionPill("退出登录", this::logout));
        header.add(tools, BorderLayout.EAST);
        return header;
    }

    private JComponent dbPill() {
        DBUtil.TlsAssessment tls = DBUtil.activeTlsAssessment();
        String full = DBUtil.activeDatabaseSummary();
        String engine = full.startsWith("MySQL") ? "MySQL" : "openGauss";
        Color dot = tls.verifiesServerIdentity() ? UiTheme.SUCCESS
                : (tls.encrypted() ? UiTheme.WARNING : UiTheme.DANGER);
        String hex = String.format("%06x", dot.getRGB() & 0xFFFFFF);
        JLabel pill = new JLabel("<html><span style='color:#" + hex + "'>●</span>&nbsp; "
                + engine + (tls.encrypted() ? " · TLS" : "") + "</html>") {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiTheme.SURFACE);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g.setColor(UiTheme.BORDER);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        pill.setOpaque(false);
        pill.setFont(UiTheme.titleFont(12, true));
        pill.setForeground(UiTheme.TEXT_MUTED);
        pill.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 13));
        pill.setToolTipText(full + " — " + tls.summary());
        return pill;
    }

    private JButton actionPill(String text, Runnable task) {
        JButton button = new JButton(text);
        button.setFont(UiTheme.font(Font.PLAIN, 12));
        button.setForeground(UiTheme.TEXT_PRIMARY);
        button.setBackground(UiTheme.SURFACE);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("FlatLaf.style",
                "arc: 10; borderWidth: 1; borderColor: #E4ECF5; background: #FFFFFF; hoverBackground: #EFF6FF; hoverBorderColor: #93C5FD; margin: 5,12,5,12");
        if (task != null) button.addActionListener(e -> task.run());
        return button;
    }

    public void navigateTo(String name) {
        if ("挂号单记录".equals(name) && links.containsKey("挂号")) {
            navigateTo("挂号");
            ((RegisterPanel) panelMap.get("挂号")).showRecords();
            return;
        }
        if ("停诊待处理".equals(name)) {
            JToggleButton refundLink = links.get("退号");
            if (refundLink != null) {
                refundLink.doClick(0);
                JPanel p = panelMap.get("退号");
                if (p instanceof RefundPanel rp) rp.switchToStoppedPending();
            }
            return;
        }
        JToggleButton link = links.get(name);
        if (link != null) link.doClick(0);
    }

    private void showModule(MenuItem item) {
        JToggleButton link = links.get(item.name);
        link.setSelected(true);
        link.scrollRectToVisible(new Rectangle(link.getSize()));
        groupChip.setText(item.group);
        title.setText(item.name);
        dateLabel.setText(LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA)));
        boolean firstOpen = link.getClientProperty("loaded") == null;
        if (firstOpen) {
            if (OVERVIEW.equals(item.name)) {
                overview = new OverviewPanel(this::navigateTo);
                panelMap.put(item.name, overview);
                pages.add(overview, item.name);
            } else {
                JPanel panel = createPanel(item.name);
                panelMap.put(item.name, panel);
                pages.add(UiTheme.workspace(panel), item.name);
            }
            link.putClientProperty("loaded", true);
        }
        cards.show(pages, item.name);
        if (OVERVIEW.equals(item.name)) overview.refresh();
        if (panelMap.get(item.name) instanceof MyRegistrationsPanel mine) mine.refresh();
        if (!firstOpen && panelMap.get(item.name) instanceof RegisterPanel booking && ROLE_PATIENT.equals(Session.getRole())) {
            booking.refreshAvailability();
        }
    }

    private void logout() {
        Session.clear();
        new LoginFrame().setVisible(true);
        dispose();
    }

    private static List<MenuItem> buildMenu(String role) {
        List<MenuItem> items = new ArrayList<>();
        if (ROLE_ADMIN.equals(role)) {
            addGroup(items, "工作台", "门诊概览");
            addGroup(items, "基础资料", "患者管理", "科室管理", "医生管理", "用户管理");
            addGroup(items, "排班号源", "排班管理", "排班查询");
            addGroup(items, "挂号收费", "挂号", "退号", "收费", "日结汇总");
            addGroup(items, "运营分析", "统计报表");
        } else if (ROLE_PATIENT.equals(role)) {
            addGroup(items, "就诊服务", "预约挂号", "我的挂号");
        } else if (ROLE_REGISTRAR.equals(role)) {
            addGroup(items, "基础资料", "患者管理");
            addGroup(items, "挂号收费", "挂号", "退号", "收费", "日结汇总");
        } else if (ROLE_DOCTOR.equals(role)) {
            addGroup(items, "医生工作", "门诊接诊");
        }
        return items;
    }

    private static void addGroup(List<MenuItem> items, String group, String... names) {
        for (String name : names) items.add(new MenuItem(group, name));
    }

    private JPanel createPanel(String name) {
        return switch (name) {
            case "排班管理" -> new SchedulePanel(this::navigateTo);
            case "排班查询" -> new ScheduleQueryPanel();
            case "挂号" -> new RegisterPanel();
            case "退号" -> new RefundPanel();
            case "收费" -> new ChargePanel();
            case "日结汇总" -> new DailySummaryPanel();
            case "门诊接诊" -> new VisitPanel();
            case "统计报表" -> new StatPanel();
            case "预约挂号" -> new RegisterPanel(() -> navigateTo("我的挂号"));
            case "我的挂号" -> new MyRegistrationsPanel();
            case "患者管理" -> new PatientPanel();
            case "科室管理" -> new DeptPanel();
            case "医生管理" -> new DoctorPanel();
            case "用户管理" -> new UserPanel();
            default -> throw new IllegalArgumentException("未知菜单：" + name);
        };
    }

    /** 现代浅色侧栏导航按钮：选中态为柔蓝胶囊 + 左侧 3px 钴蓝指示条。 */
    private static final class NavButton extends JToggleButton {
        private boolean hover;

        NavButton(String text, Icon icon) {
            super(text, icon);
            setHorizontalAlignment(SwingConstants.LEFT);
            setIconTextGap(12);
            setFont(UiTheme.font(Font.PLAIN, 13));
            setForeground(UiTheme.NAV_TEXT);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 12));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 31));
            setPreferredSize(new Dimension(200, 31));
            setAlignmentX(0);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (isSelected()) {
                g.setColor(UiTheme.primarySoft());
                g.fill(new RoundRectangle2D.Double(0, 0, w, h, 10, 10));
                g.setColor(UiTheme.PRIMARY);
                g.fillRoundRect(0, 7, 3, h - 14, 3, 3);
                setForeground(UiTheme.PRIMARY);
                setFont(UiTheme.titleFont(13, true));
            } else {
                if (hover) {
                    g.setColor(UiTheme.surfaceTint());
                    g.fill(new RoundRectangle2D.Double(0, 0, w, h, 10, 10));
                }
                setForeground(hover ? UiTheme.textPrimary() : UiTheme.textMuted());
                setFont(UiTheme.font(Font.PLAIN, 13));
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    static final class LogoMark extends JComponent {
        private final int size;

        LogoMark(int size) { this.size = size; }

        @Override public Dimension getPreferredSize() { return new Dimension(size, size); }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int y = (getHeight() - size) / 2;
            BufferedImage icon = ArtAssets.load(ArtAssets.APP_ICON);
            if (icon != null) {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(ArtAssets.scaled(icon, size * 2), 0, y, size, size, null);
                g.dispose();
                return;
            }
            g.setColor(UiTheme.PRIMARY);
            g.fillRoundRect(0, y, size, size, size / 3, size / 3);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(Math.max(2f, size / 11f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int c = size / 2, arm = size / 4;
            g.drawLine(c, y + c - arm, c, y + c + arm);
            g.drawLine(c - arm, y + c, c + arm, y + c);
            g.dispose();
        }
    }
}
