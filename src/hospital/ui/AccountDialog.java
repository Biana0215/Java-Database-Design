package hospital.ui;

import hospital.entity.Patient;
import hospital.service.BusinessException;
import hospital.service.DatabaseConfigService;
import hospital.service.SysUserService;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;
import hospital.util.DBUtil;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** 三种账号相关操作共用的模态表单。数据库配置新增实时 TLS 校验等级提示。 */
final class AccountDialog extends JDialog {
    private final JPanel fields = new JPanel(new GridBagLayout());
    private final JButton submit;
    private final JButton cancel = new JButton("取消");
    private final JButton test = new JButton("测试连接");
    private final JLabel hint = new JLabel();
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));

    private AccountDialog(JFrame owner, String title, String action, String help) {
        super(owner, title, true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        JPanel content = new JPanel(new BorderLayout(0, 14));
        content.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 20));
        hint.setText(help);
        hint.setForeground(UiTheme.TEXT_MUTED);
        content.add(hint, BorderLayout.NORTH);
        content.add(fields, BorderLayout.CENTER);
        submit = new JButton(action);
        submit.setBackground(UiTheme.PRIMARY);
        submit.setForeground(Color.WHITE);
        cancel.addActionListener(e -> dispose());
        actions.add(cancel);
        actions.add(submit);
        content.add(actions, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(submit);
    }

    private <T extends JComponent> T addRow(String label, T input) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = fields.getComponentCount() / 2;
        g.gridx = 0;
        g.insets = new Insets(5, 0, 5, 10);
        g.anchor = GridBagConstraints.LINE_END;
        JLabel caption = new JLabel(label);
        caption.setLabelFor(input);
        fields.add(caption, g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        fields.add(input, g);
        return input;
    }

    private void open() {
        UiTheme.styleControls(getContentPane());
        pack();
        setLocationRelativeTo(getOwner());
        setVisible(true);
    }

    static void register(JFrame owner, Consumer<String> accepted) {
        AccountDialog d = new AccountDialog(owner, "注册患者账号", "注册并建档",
                "<html>注册后可为本人预约挂号，密码至少 6 位。<br>已有就诊档案？请联系管理员核验身份并关联账号。</html>");
        JTextField username = d.addRow("用户名", new JTextField(20));
        JPasswordField password = d.addRow("密码", new JPasswordField(20));
        JPasswordField confirm = d.addRow("确认密码", new JPasswordField(20));
        JTextField patientName = d.addRow("就诊人姓名", new JTextField(20));
        JTextField phone = d.addRow("联系电话", new JTextField(20));
        JComboBox<String> gender = d.addRow("性别", new JComboBox<>(new String[]{"不填写", "男", "女"}));
        JTextField idCard = d.addRow("证件号（选填）", new JTextField(20));
        d.submit.addActionListener(e -> {
            String name = username.getText().trim();
            String pass = new String(password.getPassword());
            String repeat = new String(confirm.getPassword());
            Patient profile = new Patient();
            profile.setPatientName(patientName.getText());
            profile.setPhone(phone.getText());
            profile.setGender(gender.getSelectedIndex() == 0 ? null : (String) gender.getSelectedItem());
            profile.setIdCard(idCard.getText());
            d.runTask(() -> new SysUserService().register(name, pass, repeat, profile), () -> {
                d.dispose();
                accepted.accept(name);
                UiUtil.info(owner, "患者账号注册成功，请使用刚设置的密码登录。");
            });
        });
        d.open();
    }

    static void changePassword(JFrame owner, Runnable logout) {
        int id = Session.getCurrentUser().getUserId();
        AccountDialog d = new AccountDialog(owner, "修改密码", "确认修改",
                "新密码至少 6 位，不能与当前密码相同，修改成功后需重新登录。");
        JPasswordField current = d.addRow("当前密码", new JPasswordField(20));
        JPasswordField password = d.addRow("新密码", new JPasswordField(20));
        JPasswordField confirm = d.addRow("确认新密码", new JPasswordField(20));
        d.submit.addActionListener(e -> {
            String old = new String(current.getPassword());
            String pass = new String(password.getPassword());
            String repeat = new String(confirm.getPassword());
            d.runTask(() -> new SysUserService().changePassword(id, old, pass, repeat), () -> {
                d.dispose();
                UiUtil.info(owner, "密码已修改，请使用新密码登录。");
                logout.run();
            });
        });
        d.open();
    }

    static void configure(JFrame owner) {
        DatabaseConfigService service = new DatabaseConfigService();
        int id = Session.getCurrentUser().getUserId();
        AccountDialog d = new AccountDialog(owner, "本机数据库配置（" + DBUtil.activeConfigFileName() + "）", "验证并保存",
                "<html>仅修改当前本机配置文件，重启程序后生效；密码绝不回显。<br>"
                        + "支持 openGauss 与 MySQL 8.4；生产环境推荐开启 verify-ca / verify-full 或 VERIFY_CA / VERIFY_IDENTITY。</html>");
        JTextField url = d.addRow("JDBC 地址", new JTextField(40));
        JTextField user = d.addRow("数据库用户", new JTextField(40));
        JPasswordField password = d.addRow("数据库密码", new JPasswordField(40));
        password.putClientProperty("JTextField.placeholderText", "地址和用户不变时留空可沿用原密码");
        JLabel tlsLabel = d.addRow("TLS 校验", new JLabel("正在读取…"));
        tlsLabel.setFont(UiTheme.font(Font.PLAIN, 12));

        Runnable updateTlsPreview = () -> {
            DBUtil.TlsAssessment tls = DBUtil.assessTls(url.getText());
            tlsLabel.setText("<html><div style='width:360px'>" + tls.level() + "：" + tls.summary() + "</div></html>");
            tlsLabel.setForeground(tls.verifiesServerIdentity() ? UiTheme.SUCCESS
                    : (tls.encrypted() ? UiTheme.WARNING : UiTheme.DANGER));
        };
        url.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateTlsPreview.run(); }
            @Override public void removeUpdate(DocumentEvent e) { updateTlsPreview.run(); }
            @Override public void changedUpdate(DocumentEvent e) { updateTlsPreview.run(); }
        });

        d.actions.add(d.test, 0);
        for (JButton button : new JButton[]{d.test, d.submit}) {
            button.addActionListener(e -> {
                boolean save = button == d.submit;
                var settings = new DatabaseConfigService.Settings(url.getText(), user.getText());
                String pass = new String(password.getPassword());
                d.runTask(() -> service.verify(id, settings, pass, save), tls -> {
                    if (save) {
                        d.dispose();
                        UiUtil.info(owner, "配置已保存到本机文件（TLS：" + tls.level()
                                + "）。\n请关闭并重新运行程序，当前进程仍使用原连接。");
                    } else {
                        UiUtil.info(d, "连接测试通过！已核对 8 张业务表及 admin 账号。\nTLS 级别："
                                + tls.level() + "\n" + tls.summary() + "\n（仅测试，尚未写入文件）");
                    }
                }, false);
            });
        }
        UiTheme.styleControls(d.getContentPane());
        d.pack();
        d.setLocationRelativeTo(owner);
        d.runTask(() -> service.load(id), config -> {
            url.setText(config.url());
            user.setText(config.user());
            updateTlsPreview.run();
            d.pack();
        }, true);
        d.setVisible(true);
    }

    private void runTask(Runnable task, Runnable success) {
        runTask(() -> {
            task.run();
            return null;
        }, ignored -> success.run(), false);
    }

    private <T> void runTask(java.util.function.Supplier<T> task, Consumer<T> success, boolean loading) {
        String help = hint.getText();
        hint.setText(loading ? "正在读取配置…" : "正在处理，请稍候…");
        setBusy(true);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return task.get();
            }

            @Override
            protected void done() {
                hint.setText(help);
                setBusy(false);
                try {
                    success.accept(get());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    dispose();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    UiUtil.error(AccountDialog.this, cause instanceof BusinessException
                            ? cause.getMessage() : "操作失败，请检查数据库连接与网络状态");
                    if (loading) dispose();
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        setDefaultCloseOperation(busy ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
        for (Component field : fields.getComponents()) field.setEnabled(!busy);
        for (Component button : actions.getComponents()) button.setEnabled(!busy);
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }
}
