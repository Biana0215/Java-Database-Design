package hospital.ui;

import hospital.service.BusinessException;
import hospital.service.DatabaseConfigService;
import hospital.service.SysUserService;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.*;
import java.awt.*;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** 三种账号相关操作共用的模态表单。仅在事件线程读写控件。 */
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
        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 16));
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

    private <T extends JTextField> T field(String label, T input) {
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
        pack();
        setLocationRelativeTo(getOwner());
        setVisible(true);
    }

    static void register(JFrame owner, Consumer<String> accepted) {
        AccountDialog d = new AccountDialog(owner, "注册账号", "提交注册",
                "<html>申请挂号员账号，管理员核实启用后方可登录。<br>用户名最多 30 字节，密码至少 6 位。</html>");
        JTextField username = d.field("用户名", new JTextField(20));
        JPasswordField password = d.field("密码", new JPasswordField(20));
        JPasswordField confirm = d.field("确认密码", new JPasswordField(20));
        d.submit.addActionListener(e -> {
            String name = username.getText().trim();
            String pass = new String(password.getPassword());
            String repeat = new String(confirm.getPassword());
            d.runTask(() -> new SysUserService().register(name, pass, repeat), () -> {
                d.dispose();
                accepted.accept(name);
                UiUtil.info(owner, "注册已提交，请联系管理员在用户管理中启用账号。");
            });
        });
        d.open();
    }

    static void changePassword(JFrame owner, Runnable logout) {
        int id = Session.getCurrentUser().getUserId();
        AccountDialog d = new AccountDialog(owner, "修改密码", "确认修改",
                "新密码至少 6 位，修改成功后请重新登录。");
        JPasswordField current = d.field("当前密码", new JPasswordField(20));
        JPasswordField password = d.field("新密码", new JPasswordField(20));
        JPasswordField confirm = d.field("确认新密码", new JPasswordField(20));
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
        AccountDialog d = new AccountDialog(owner, "数据库配置", "验证并保存",
                "<html>仅修改本机的 db.properties，重启程序后生效。<br>地址和用户名不变时，密码留空可沿用原密码。</html>");
        JTextField url = d.field("JDBC 地址", new JTextField(35));
        JTextField user = d.field("数据库用户", new JTextField(35));
        JPasswordField password = d.field("数据库密码", new JPasswordField(35));
        d.actions.add(d.test, 0);
        for (JButton button : new JButton[]{d.test, d.submit}) {
            button.addActionListener(e -> {
                boolean save = button == d.submit;
                var settings = new DatabaseConfigService.Settings(url.getText(), user.getText());
                String pass = new String(password.getPassword());
                d.runTask(() -> service.verify(id, settings, pass, save), () -> {
                    if (save) {
                        d.dispose();
                        UiUtil.info(owner, "配置已保存。请关闭并重新运行程序，当前连接仍使用原配置。");
                    } else {
                        UiUtil.info(d, "连接成功，已核对系统表及 admin 账号。未写入配置。");
                    }
                });
            });
        }
        d.pack();
        d.setLocationRelativeTo(owner);
        d.runTask(() -> service.load(id), config -> {
            url.setText(config.url());
            user.setText(config.user());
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
            @Override protected T doInBackground() {
                return task.get();
            }
            @Override protected void done() {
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
                            ? cause.getMessage() : "操作失败，请检查数据库连接");
                    if (loading) dispose();
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        setDefaultCloseOperation(busy ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
        for (Component field : fields.getComponents()) field.setEnabled(!busy);
        for (Component button : actions.getComponents()) button.setEnabled(!busy);
    }
}
