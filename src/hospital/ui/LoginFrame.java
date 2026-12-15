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
import java.util.concurrent.ExecutionException;

/**
 * 现代蓝白通透登录窗口：
 * 左侧 3D 毛玻璃医疗视觉主图 + 右侧高留白表单 + 钴蓝渐变登录按钮。
 */
public class LoginFrame extends JFrame {
    private final SysUserService userService = new SysUserService();
    private final JTextField usernameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JButton loginButton = new GradientLoginButton("立即登录");
    private final JButton registerButton = new JButton("注册患者账号");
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
        panel.setPreferredSize(new Dimension(448, 568));
        panel.setBorder(BorderFactory.createEmptyBorder(36, 40, 32, 40));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel mark = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        mark.setOpaque(false);
        mark.setAlignmentX(0);
        mark.setBorder(BorderFactory.createEmptyBorder(0, -10, 0, 0));
        mark.add(new MainFrame.LogoMark(32));
        mark.add(text("智慧门诊", 15, true, Color.WHITE));
        top.add(mark);
        top.add(Box.createVerticalStrut(30));

        JLabel title = text("医院挂号系统", 32, true, Color.WHITE);
        title.setAlignmentX(0);
        top.add(title);
        top.add(Box.createVerticalStrut(8));

        JLabel sub = text("预约挂号  ·  诊间服务  ·  门诊结算", 14, false, new Color(0xDBEAFE));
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
        footPill.add(text("按科室选号  ·  查看预约  ·  自助退号", 12, false, new Color(0xEFF6FF)));
        panel.add(footPill, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel form() {
        JPanel page = new JPanel(new GridBagLayout());
        page.setBackground(UiTheme.SURFACE);
        page.setPreferredSize(new Dimension(524, 568));

        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;

        c.insets = new Insets(0, 0, 4, 0);
        body.add(text("欢迎登录", 28, true, UiTheme.TEXT_PRIMARY), c);
        c.insets = new Insets(0, 0, 24, 0);
        body.add(text("请使用患者账号或院内工作账号登录", 13, false, UiTheme.TEXT_MUTED), c);

        usernameField.putClientProperty("JTextField.placeholderText", "请输入用户名");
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
        footer.add(text("首次就诊？", 13, false, UiTheme.TEXT_MUTED));
        registerButton.setForeground(UiTheme.PRIMARY);
        registerButton.setFont(UiTheme.titleFont(13, true));
        registerButton.setContentAreaFilled(false);
        registerButton.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        registerButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        footer.add(registerButton);
        c.insets = new Insets(0, 0, 14, 0);
        body.add(footer, c);

        page.add(body);
        return page;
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
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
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
