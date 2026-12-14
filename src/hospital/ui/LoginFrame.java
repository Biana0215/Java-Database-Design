package hospital.ui;

import hospital.entity.SysUser;
import hospital.service.SysUserService;
import hospital.ui.common.ArtAssets;
import hospital.ui.common.Glyph;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;
import hospital.util.DBUtil;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

/**
 * 现代蓝白通透登录窗口：
 * 左侧 3D 毛玻璃医疗视觉主图 + 右侧高留白表单 + 分段胶囊双库切换器 + 钴蓝渐变登录按钮。
 */
public class LoginFrame extends JFrame {
    private final SysUserService userService = new SysUserService();
    private final List<DBUtil.ConfigOption> configOptions = new ArrayList<>();
    private final JPanel segmentBar = new JPanel(new GridLayout(1, 0, 4, 0));
    private final List<JToggleButton> segmentButtons = new ArrayList<>();
    private final JLabel dbBadge = new JLabel(" ");
    private final JTextField usernameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JButton loginButton = new GradientLoginButton("立即登录");
    private final JButton registerButton = new JButton("申请注册账号");
    private boolean populatingConfig;
    private boolean loggingIn;

    public LoginFrame() {
        super("医院挂号系统 · 登录");
        setIconImages(ArtAssets.windowIcons());
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout());
        root.add(hero(), BorderLayout.WEST);
        root.add(form(), BorderLayout.CENTER);
        setContentPane(root);
        getRootPane().setDefaultButton(loginButton);

        loginButton.addActionListener(e -> doLogin());
        registerButton.addActionListener(e -> AccountDialog.register(this, name -> {
            usernameField.setText(name);
            passwordField.setText("");
        }));
        usernameField.addActionListener(e -> doLogin());
        passwordField.addActionListener(e -> doLogin());

        loadConfigOptions();
        DBUtil.warmUpAsync();
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private JPanel hero() {
        final BufferedImage art = ArtAssets.load(ArtAssets.LOGIN_ART);
        JPanel panel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(0x1E40AF), getWidth(), getHeight(), new Color(0x3B82F6)));
                g.fillRect(0, 0, getWidth(), getHeight());
                if (art != null) {
                    ArtAssets.paintCover(g, art, 0, 0, getWidth(), getHeight(), 0.5, 0.5);
                    // 顶部柔暗衬托白色大标题，底部轻柔压暗衬托胶囊条
                    g.setPaint(new GradientPaint(0, 0, new Color(18, 42, 118, 125), 0, getHeight() * 0.42f, new Color(18, 42, 118, 0)));
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.setPaint(new GradientPaint(0, getHeight() * 0.78f, new Color(18, 42, 118, 0), 0, getHeight(), new Color(18, 42, 118, 105)));
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
                g.dispose();
            }
        };
        panel.setPreferredSize(new Dimension(448, 624));
        panel.setBorder(BorderFactory.createEmptyBorder(36, 40, 32, 40));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel mark = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        mark.setOpaque(false);
        mark.setAlignmentX(0);
        mark.setBorder(BorderFactory.createEmptyBorder(0, -10, 0, 0));
        mark.add(new MainFrame.LogoMark(32));
        mark.add(text("智慧门诊工作站", 15, true, Color.WHITE));
        top.add(mark);
        top.add(Box.createVerticalStrut(30));

        JLabel title = text("医院挂号系统", 32, true, Color.WHITE);
        title.setAlignmentX(0);
        top.add(title);
        top.add(Box.createVerticalStrut(8));

        JLabel sub = text("预约挂号  ·  收费结算  ·  医生接诊", 14, false, new Color(0xDBEAFE));
        sub.setAlignmentX(0);
        top.add(sub);
        panel.add(top, BorderLayout.NORTH);

        // 底部轻通透毛玻璃亮点条
        JPanel footPill = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(15, 23, 42, 96));
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.setColor(new Color(255, 255, 255, 64));
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.dispose();
            }
        };
        footPill.setOpaque(false);
        footPill.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        footPill.add(text("openGauss / MySQL 双库强一致  ·  高并发零超卖", 12, false, new Color(0xEFF6FF)));
        panel.add(footPill, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel form() {
        JPanel page = new JPanel(new GridBagLayout());
        page.setBackground(UiTheme.SURFACE);
        page.setPreferredSize(new Dimension(524, 624));

        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;

        c.insets = new Insets(0, 0, 4, 0);
        body.add(text("欢迎登录", 28, true, UiTheme.TEXT_PRIMARY), c);
        c.insets = new Insets(0, 0, 24, 0);
        body.add(text("请选择数据源并使用已启用的院内账号登录", 13, false, UiTheme.TEXT_MUTED), c);

        // 现代分段胶囊双库切换器
        c.insets = new Insets(0, 0, 6, 0);
        body.add(text("数据源切换", 12, true, UiTheme.TEXT_MUTED), c);

        JPanel segWrap = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiTheme.surfaceTint());
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g.setColor(UiTheme.borderColor());
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g.dispose();
            }
        };
        segWrap.setOpaque(false);
        segWrap.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        segmentBar.setOpaque(false);
        segWrap.add(segmentBar, BorderLayout.CENTER);
        segWrap.setPreferredSize(new Dimension(356, 42));
        c.insets = new Insets(0, 0, 6, 0);
        body.add(segWrap, c);

        dbBadge.setFont(UiTheme.font(Font.PLAIN, 12));
        c.insets = new Insets(0, 2, 18, 0);
        body.add(dbBadge, c);

        usernameField.putClientProperty("JTextField.placeholderText", "请输入用户名（如 admin / guahao / doctor1）");
        passwordField.putClientProperty("JTextField.placeholderText", "请输入登录密码");
        for (JTextField input : new JTextField[]{usernameField, passwordField}) {
            boolean password = input == passwordField;
            c.insets = new Insets(0, 0, 6, 0);
            JLabel label = text(password ? "密码" : "用户名", 12, true, UiTheme.TEXT_MUTED);
            label.setLabelFor(input);
            body.add(label, c);
            c.insets = new Insets(0, 0, password ? 24 : 16, 0);
            input.setPreferredSize(new Dimension(356, 44));
            input.setFont(UiTheme.font(Font.PLAIN, 14));
            input.putClientProperty("FlatLaf.style", "arc: 12; borderColor: #DCE4F0; focusedBorderColor: #2563EB");
            input.putClientProperty("JTextField.leadingIcon", new Glyph(password ? "修改密码" : "用户名", 17));
            body.add(input, c);
        }

        c.insets = new Insets(0, 0, 14, 0);
        loginButton.setPreferredSize(new Dimension(356, 46));
        loginButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        body.add(loginButton, c);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        footer.setOpaque(false);
        footer.add(text("还没有院内账号？", 13, false, UiTheme.TEXT_MUTED));
        registerButton.setForeground(UiTheme.PRIMARY);
        registerButton.setFont(UiTheme.titleFont(13, true));
        registerButton.setContentAreaFilled(false);
        registerButton.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        registerButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        footer.add(registerButton);
        c.insets = new Insets(0, 0, 14, 0);
        body.add(footer, c);

        JLabel demoHint = UiTheme.pill("演示账号：admin / guahao / doctor1  ·  初始密码 123456",
                UiTheme.TEXT_MUTED, new Color(0xF1F5F9));
        demoHint.setHorizontalAlignment(SwingConstants.CENTER);
        c.insets = new Insets(0, 0, 0, 0);
        body.add(demoHint, c);

        page.add(body);
        return page;
    }

    private void loadConfigOptions() {
        populatingConfig = true;
        try {
            configOptions.clear();
            segmentButtons.clear();
            segmentBar.removeAll();
            List<DBUtil.ConfigOption> options = DBUtil.listAvailableConfigs();
            String activeFile = DBUtil.activeConfigFileName();
            ButtonGroup group = new ButtonGroup();
            for (DBUtil.ConfigOption opt : options) {
                configOptions.add(opt);
                String label = opt.toString();
                if (label.contains("openGauss")) label = "openGauss（共享）";
                else if (label.contains("MySQL")) label = "MySQL 8.4";
                SegmentPill btn = new SegmentPill(label);
                boolean active = opt.path() != null && opt.path().getFileName().toString().equalsIgnoreCase(activeFile);
                btn.setSelected(active);
                btn.addActionListener(e -> onConfigSelected(opt));
                group.add(btn);
                segmentButtons.add(btn);
                segmentBar.add(btn);
            }
            if (segmentButtons.stream().noneMatch(AbstractButton::isSelected) && !segmentButtons.isEmpty()) {
                segmentButtons.get(0).setSelected(true);
            }
            segmentBar.revalidate();
            segmentBar.repaint();
            refreshDbBadge();
        } finally {
            populatingConfig = false;
        }
    }

    private void onConfigSelected(DBUtil.ConfigOption opt) {
        if (populatingConfig || loggingIn || opt == null || opt.path() == null) return;
        String targetName = opt.path().getFileName().toString();
        if (targetName.equalsIgnoreCase(DBUtil.activeConfigFileName())) {
            segmentBar.repaint();
            return;
        }
        DBUtil.switchConfig(opt.path());
        refreshDbBadge();
        segmentBar.repaint();
        DBUtil.warmUpAsync();
    }

    private void refreshDbBadge() {
        DBUtil.TlsAssessment tls = DBUtil.activeTlsAssessment();
        String full = DBUtil.activeDatabaseSummary();
        String suffix = "（" + DBUtil.activeConfigFileName() + "）";
        String compact = full.endsWith(suffix) ? full.substring(0, full.length() - suffix.length()) : full;
        dbBadge.setText("● " + compact);
        dbBadge.setToolTipText(full + " — " + tls.summary());
        if (tls.verifiesServerIdentity()) {
            dbBadge.setForeground(UiTheme.SUCCESS);
        } else if (tls.encrypted()) {
            dbBadge.setForeground(UiTheme.WARNING);
        } else {
            dbBadge.setForeground(UiTheme.DANGER);
        }
    }

    private static JLabel text(String text, int size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(UiTheme.titleFont(size, bold));
        label.setForeground(color);
        return label;
    }

    private void doLogin() {
        if (loggingIn) return;
        String username = UiUtil.requireText(usernameField, "用户名");
        String password = new String(passwordField.getPassword());
        if (username == null || password.isEmpty()) {
            UiUtil.warn(this, "请输入用户名和密码");
            if (username == null) usernameField.requestFocusInWindow();
            else passwordField.requestFocusInWindow();
            return;
        }
        setBusy(true);
        new SwingWorker<SysUser, Void>() {
            @Override
            protected SysUser doInBackground() {
                return userService.login(username, password);
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    SysUser user = get();
                    Session.setCurrentUser(user);
                    new MainFrame(user).setVisible(true);
                    dispose();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    UiUtil.error(LoginFrame.this, "登录被中断，请重试");
                } catch (ExecutionException e) {
                    UiUtil.error(LoginFrame.this, resolveMessage(e.getCause()));
                    passwordField.setText("");
                    passwordField.requestFocusInWindow();
                }
            }
        }.execute();
    }

    private static String resolveMessage(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && !message.trim().isEmpty()) return message;
            current = current.getCause();
        }
        return "登录失败，请稍后重试";
    }

    private void setBusy(boolean busy) {
        loggingIn = busy;
        loginButton.setText(busy ? "正在连接并验证…" : "立即登录");
        loginButton.setEnabled(!busy);
        registerButton.setEnabled(!busy);
        for (JToggleButton b : segmentButtons) b.setEnabled(!busy);
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
    }

    /** Apple 风格分段胶囊切换按钮（纯自绘文字，不在 paintComponent 内改属性避免重绘抖动）。 */
    private static final class SegmentPill extends JToggleButton {
        private boolean hover;

        SegmentPill(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(UiTheme.titleFont(12, true));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (isSelected()) {
                g.setColor(UiTheme.surface());
                g.fill(new RoundRectangle2D.Double(0, 0, w, h, 10, 10));
                g.setColor(UiTheme.borderColor());
                g.draw(new RoundRectangle2D.Double(0, 0, w - 1, h - 1, 10, 10));
            } else if (hover) {
                g.setColor(new Color(37, 99, 235, 14));
                g.fill(new RoundRectangle2D.Double(0, 0, w, h, 10, 10));
            }
            g.setFont(getFont());
            g.setColor(isSelected() ? UiTheme.PRIMARY : (hover ? UiTheme.textPrimary() : UiTheme.textMuted()));
            FontMetrics fm = g.getFontMetrics();
            String label = getText() == null ? "" : getText();
            g.drawString(label, (w - fm.stringWidth(label)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** 钴蓝渐变主登录按钮。 */
    private static final class GradientLoginButton extends JButton {
        private boolean hover;

        GradientLoginButton(String text) {
            super(text);
            setFont(UiTheme.titleFont(15, true));
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color c1 = !isEnabled() ? new Color(0x94A3B8) : (hover ? new Color(0x1D4ED8) : new Color(0x2563EB));
            Color c2 = !isEnabled() ? new Color(0xCBD5E1) : (hover ? new Color(0x2563EB) : new Color(0x3B82F6));
            g.setPaint(new GradientPaint(0, 0, c1, getWidth(), 0, c2));
            g.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 12, 12));
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
