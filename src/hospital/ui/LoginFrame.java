package hospital.ui;

import hospital.entity.SysUser;
import hospital.service.SysUserService;
import hospital.ui.common.CampusArt;
import hospital.ui.common.Glyph;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.*;
import java.awt.*;
import java.util.concurrent.ExecutionException;

public class LoginFrame extends JFrame {
    private final SysUserService userService = new SysUserService();
    private final JTextField usernameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JButton loginButton = new JButton("登录");
    private final JButton registerButton = new JButton("注册账号");
    private boolean loggingIn;

    public LoginFrame() {
        super("医院挂号系统 · 登录");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JPanel root = new JPanel(new GridLayout(1, 2));
        root.add(brand());
        root.add(form());
        setContentPane(root);
        getRootPane().setDefaultButton(loginButton);
        loginButton.addActionListener(e -> doLogin());
        registerButton.addActionListener(e -> AccountDialog.register(this, name -> {
            usernameField.setText(name);
            passwordField.setText("");
        }));
        usernameField.addActionListener(e -> doLogin());
        passwordField.addActionListener(e -> doLogin());
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private JPanel brand() {
        JPanel panel = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = (Graphics2D) graphics.create();
                g.setPaint(new GradientPaint(0,0,UiTheme.NAV,getWidth()/2f,getHeight(),new Color(0x147B79)));
                g.fillRect(0,0,getWidth(),getHeight());
                CampusArt.paint(g,getWidth(),getHeight(),Math.min(getWidth(),(int)((getHeight()-190)/0.68)));
                g.dispose();
            }
        };
        panel.setPreferredSize(new Dimension(448,540));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx=0; c.weightx=1; c.anchor=GridBagConstraints.NORTHWEST;
        c.insets=new Insets(39,42,0,0);
        JLabel mark = text("门诊工作站",16,true,Color.WHITE);
        mark.setIcon(new Glyph("标志",34)); mark.setIconTextGap(12);mark.setForeground(UiTheme.MINT);
        panel.add(mark,c);
        c.insets=new Insets(54,42,0,0);
        panel.add(text("医院挂号系统",34,true,Color.WHITE),c);
        c.insets=new Insets(10,43,0,0); c.weighty=1;
        panel.add(text("挂号预约   /   收费结算   /   门诊就诊",15,false,new Color(0xB6DCDB)),c);
        return panel;
    }

    private JPanel form() {
        JPanel page = new JPanel(new GridBagLayout());
        JPanel body = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx=0; c.fill=GridBagConstraints.HORIZONTAL; c.weightx=1;
        body.add(text("欢迎登录",28,true,UiTheme.TEXT_PRIMARY),c);
        c.insets=new Insets(8,0,30,0);
        body.add(text("请使用已启用的院内账号登录",14,false,UiTheme.TEXT_MUTED),c);
        usernameField.putClientProperty("JTextField.placeholderText", "请输入用户名");
        passwordField.putClientProperty("JTextField.placeholderText", "请输入密码");
        for(JTextField input : new JTextField[]{usernameField,passwordField}) {
            boolean password = input == passwordField;
            c.insets=new Insets(0,0,7,0);
            JLabel label=text(password ? "密码" : "用户名",14,true,UiTheme.TEXT_PRIMARY);
            label.setLabelFor(input);
            body.add(label,c);
            c.insets=new Insets(0,0,password ? 27 : 20,0);
            input.putClientProperty("FlatLaf.style", "arc: 16; borderColor: #CCDADD; focusedBorderColor: #007D75");
            input.setPreferredSize(new Dimension(316,46));
            input.putClientProperty("JTextField.leadingIcon",new Glyph(password ? "修改密码" : "用户名",18));
            body.add(input,c);
        }
        c.insets=new Insets(0,0,18,0);
        loginButton.setFont(UiTheme.titleFont(16,true));
        loginButton.putClientProperty("FlatLaf.style", "arc: 18; borderWidth: 0; focusWidth: 0; hoverBackground: #006E67");
        loginButton.setBackground(UiTheme.PRIMARY);
        loginButton.setForeground(Color.WHITE);
        loginButton.setPreferredSize(new Dimension(316,46));
        loginButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        body.add(loginButton,c);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER,4,0));
        footer.add(text("还没有账号？",13,false,UiTheme.TEXT_MUTED));
        registerButton.setForeground(UiTheme.PRIMARY);
        registerButton.setFont(UiTheme.titleFont(13,true));
        registerButton.setContentAreaFilled(false);
        registerButton.setBorder(BorderFactory.createEmptyBorder(4,4,4,4));
        registerButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        footer.add(registerButton);
        c.insets=new Insets(0,0,0,0);
        body.add(footer,c);
        page.add(body);
        return page;
    }

    private static JLabel text(String text,int size,boolean bold,Color color) {
        JLabel label=new JLabel(text);
        label.setFont(UiTheme.titleFont(size,bold));
        label.setForeground(color);
        return label;
    }

    /**
     * 校验本地输入后异步调用业务层登录，避免界面卡死。
     */
    private void doLogin() {
        if (loggingIn) {
            return;
        }

        String username = UiUtil.requireText(usernameField, "用户名");
        String password = new String(passwordField.getPassword());
        if (username == null || password.isEmpty()) {
            UiUtil.warn(this, "请输入用户名和密码");
            if (username == null) {
                usernameField.requestFocusInWindow();
            } else {
                passwordField.requestFocusInWindow();
            }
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

    /**
     * 沿着 cause 链找第一条非空提示，避免 ExceptionInInitializerError 这类无 message 的异常把原因吞掉。
     */
    private static String resolveMessage(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && !message.trim().isEmpty()) {
                return message;
            }
            current = current.getCause();
        }
        return "登录失败，请稍后重试";
    }

    /**
     * 切换登录中状态，同时锁住操作按钮。
     */
    private void setBusy(boolean busy) {
        loggingIn = busy;
        loginButton.setText(busy ? "登录中…" : "登录");
        loginButton.setEnabled(!busy);
        registerButton.setEnabled(!busy);
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
    }
}
