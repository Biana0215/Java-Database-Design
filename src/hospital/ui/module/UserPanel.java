package hospital.ui.module;

import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.SysUser;
import hospital.service.DoctorService;
import hospital.service.SysUserService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * 用户管理：异步真分页、角色/状态/关键词筛选、内置 admin 保护、密码强度校验与后端管理员鉴权。
 */
public class UserPanel extends JPanel {

    private static final String[] COLUMNS = {"编号", "用户名", "角色", "关联医生", "状态"};
    private static final String[] ROLES = {"挂号员", "医生", "管理员"};
    private static final String[] ROLE_FILTER = {"全部角色", "管理员", "挂号员", "医生"};
    private static final String[] STATUS_FILTER = {"全部状态", "启用", "停用"};
    private static final String ROLE_DOCTOR = "医生";
    private static final String STATUS_ENABLED = "启用";
    private static final String STATUS_DISABLED = "停用";
    private static final String NONE = "—";

    private final SysUserService userService = new SysUserService();
    private final DoctorService doctorService = new DoctorService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final JTextField keywordField = new JTextField(14);
    private final JComboBox<String> roleCombo = new JComboBox<>(ROLE_FILTER);
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_FILTER);
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton renameButton = new JButton("修改用户名");
    private final JButton addButton = new JButton("新增用户");
    private final JButton toggleButton = new JButton("启用/停用");
    private final JButton resetButton = new JButton("重置密码");
    private final JButton refreshButton = new JButton("刷新");
    private final PaginationBar paginationBar;

    private final List<SysUser> rows = new ArrayList<>();

    public UserPanel() {
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        paginationBar = new PaginationBar(20, (page, size) -> loadPage(page, size));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildBottomArea(), BorderLayout.SOUTH);

        installCenterRenderer();
        bindEvents();
        loadPage(1, paginationBar.getPageSize());
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        keywordField.putClientProperty("JTextField.placeholderText", "用户名 / 关联医生");
        roleCombo.setPreferredSize(new Dimension(112, 32));
        statusCombo.setPreferredSize(new Dimension(108, 32));
        bar.add(new JLabel("关键词："));
        bar.add(keywordField);
        bar.add(new JLabel("角色："));
        bar.add(roleCombo);
        bar.add(new JLabel("状态："));
        bar.add(statusCombo);
        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton resetFilter = new JButton("重置筛选");
        resetFilter.addActionListener(e -> {
            keywordField.setText("");
            roleCombo.setSelectedIndex(0);
            statusCombo.setSelectedIndex(0);
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        bar.add(resetFilter);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("账号列表（自助注册的挂号员默认为停用，核实后请启用）"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(addButton);
        bar.add(renameButton);
        bar.add(toggleButton);
        bar.add(resetButton);
        bar.add(refreshButton);
        bottom.add(bar, BorderLayout.SOUTH);
        return bottom;
    }

    private void installCenterRenderer() {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                return c;
            }
        };
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private void bindEvents() {
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        keywordField.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        roleCombo.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        statusCombo.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        addButton.addActionListener(e -> openCreateDialog());
        renameButton.addActionListener(e -> rename());
        toggleButton.addActionListener(e -> toggleStatus());
        resetButton.addActionListener(e -> resetPassword());
        refreshButton.addActionListener(e -> loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize()));
    }

    private void loadPage(int page, int pageSize) {
        String keyword = keywordField.getText();
        String role = roleCombo.getSelectedIndex() == 0 ? null : (String) roleCombo.getSelectedItem();
        String status = statusCombo.getSelectedIndex() == 0 ? null : (String) statusCombo.getSelectedItem();
        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在加载账号列表…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> userService.searchPage(keyword, role, status, page, pageSize),
                this::renderPage,
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<SysUser> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (SysUser user : result.items()) {
            rows.add(user);
            data.add(new Object[]{
                    user.getUserId(),
                    value(user.getUsername()),
                    value(user.getRole()),
                    value(user.getDoctorName()).isEmpty() ? NONE : user.getDoctorName(),
                    value(user.getStatus())
            });
        }
        TableUtil.setEmptyText(table, "暂无符合条件的账号");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private void openCreateDialog() {
        UserCreateDialog dialog = new UserCreateDialog(this);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }
    }

    private void rename() {
        SysUser user = selectedUser();
        if (user == null) {
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }
        String username = JOptionPane.showInputDialog(this, "请输入新的登录用户名（最多 30 字节）：", user.getUsername());
        if (username == null || username.trim().equals(user.getUsername())) {
            return;
        }
        AsyncRunner.run(this, null, null, () -> {
            userService.rename(user.getUserId(), username, operatorId);
            return username.trim();
        }, updated -> {
            UiUtil.info(this, "用户名已修改为：" + updated);
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, addButton, renameButton, toggleButton, resetButton, refreshButton);
    }

    private void toggleStatus() {
        SysUser user = selectedUser();
        if (user == null) {
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }
        boolean enabled = STATUS_ENABLED.equals(user.getStatus());
        String targetStatus = enabled ? STATUS_DISABLED : STATUS_ENABLED;
        String message = enabled
                ? "确认停用账号“" + value(user.getUsername()) + "”？\n停用后该账号将无法登录，历史单据操作人记录保留。"
                : "确认启用账号“" + value(user.getUsername()) + "”？\n启用后该账号可正常登录。";
        if (!UiUtil.confirm(this, message)) {
            return;
        }
        AsyncRunner.run(this, null, null, () -> {
            userService.changeStatus(user.getUserId(), targetStatus, operatorId);
            return targetStatus;
        }, st -> {
            UiUtil.info(this, "账号已" + st);
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, addButton, renameButton, toggleButton, resetButton, refreshButton);
    }

    private void resetPassword() {
        SysUser user = selectedUser();
        if (user == null) {
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }
        while (true) {
            JPasswordField firstField = new JPasswordField(14);
            JPasswordField secondField = new JPasswordField(14);
            JPanel form = new JPanel(new GridLayout(2, 2, 8, 8));
            form.add(new JLabel("新密码（至少 6 位）："));
            form.add(firstField);
            form.add(new JLabel("确认新密码："));
            form.add(secondField);

            int result = JOptionPane.showConfirmDialog(this, form,
                    "重置密码 - " + value(user.getUsername()),
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            String first = new String(firstField.getPassword());
            String second = new String(secondField.getPassword());
            if (first.isBlank() || first.length() < 6) {
                UiUtil.warn(this, "新密码至少 6 位，且不能全为空白");
                continue;
            }
            if (!first.equals(second)) {
                UiUtil.warn(this, "两次输入的密码不一致，请重新输入");
                continue;
            }
            AsyncRunner.run(this, null, null, () -> {
                userService.resetPassword(user.getUserId(), first, operatorId);
                return Boolean.TRUE;
            }, ignored -> UiUtil.info(this, "密码已重置"),
                    addButton, renameButton, toggleButton, resetButton, refreshButton);
            return;
        }
    }

    private void updateButtons() {
        SysUser user = selectedUser();
        boolean selected = user != null;
        boolean isBuiltInAdmin = selected && "admin".equalsIgnoreCase(user.getUsername());
        boolean isSelf = selected && user.getUserId() == currentUserId();
        renameButton.setEnabled(selected && !isBuiltInAdmin);
        toggleButton.setEnabled(selected && !isBuiltInAdmin && !isSelf);
        resetButton.setEnabled(selected);
        toggleButton.setText(selected
                ? (STATUS_ENABLED.equals(user.getStatus()) ? "停用" : "启用")
                : "启用/停用");
    }

    private SysUser selectedUser() {
        int index = TableUtil.getSelectedRowModelIndex(table);
        if (index < 0 || index >= rows.size()) {
            return null;
        }
        return rows.get(index);
    }

    private static int currentUserId() {
        SysUser u = Session.getCurrentUser();
        return u == null ? -1 : u.getUserId();
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }

    private static final class DoctorItem {
        private final int doctorId;
        private final String label;

        private DoctorItem(int doctorId, String label) {
            this.doctorId = doctorId;
            this.label = label == null ? "" : label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final class UserCreateDialog extends JDialog {

        private final JTextField usernameField = new JTextField(16);
        private final JPasswordField passwordField = new JPasswordField(16);
        private final JComboBox<String> roleComboBox = new JComboBox<>(ROLES);
        private final JComboBox<DoctorItem> doctorComboBox = new JComboBox<>();
        private final JLabel statusLabel = new JLabel(" ");
        private final JButton okButton = new JButton("确定");
        private final JButton cancelButton = new JButton("取消");
        private boolean confirmed;

        private UserCreateDialog(Component parent) {
            super(SwingUtilities.getWindowAncestor(parent), "新增用户", ModalityType.APPLICATION_MODAL);
            initUi(parent);
            loadDoctorsAsync();
        }

        private boolean isConfirmed() {
            return confirmed;
        }

        private void initUi(Component parent) {
            setLayout(new BorderLayout(0, 6));
            setResizable(false);

            JPanel form = new JPanel(new GridLayout(4, 2, 10, 10));
            form.setBorder(BorderFactory.createEmptyBorder(16, 18, 6, 18));
            usernameField.putClientProperty("JTextField.placeholderText", "最多 30 字节");
            passwordField.putClientProperty("JTextField.placeholderText", "至少 6 位");
            form.add(new JLabel("用户名："));
            form.add(usernameField);
            form.add(new JLabel("初始密码："));
            form.add(passwordField);
            form.add(new JLabel("角色："));
            form.add(roleComboBox);
            form.add(new JLabel("关联医生："));
            form.add(doctorComboBox);

            JPanel bottom = new JPanel(new BorderLayout());
            bottom.setBorder(BorderFactory.createEmptyBorder(0, 18, 12, 18));
            statusLabel.setForeground(UiTheme.TEXT_MUTED);
            bottom.add(statusLabel, BorderLayout.WEST);

            JPanel buttonBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            okButton.setBackground(UiTheme.PRIMARY);
            okButton.setForeground(Color.WHITE);
            okButton.addActionListener(e -> onCreate());
            cancelButton.addActionListener(e -> dispose());
            buttonBar.add(cancelButton);
            buttonBar.add(okButton);
            bottom.add(buttonBar, BorderLayout.EAST);

            roleComboBox.addActionListener(e -> updateDoctorEnabled());
            updateDoctorEnabled();

            add(form, BorderLayout.CENTER);
            add(bottom, BorderLayout.SOUTH);
            getRootPane().setDefaultButton(okButton);
            setSize(440, 285);
            setLocationRelativeTo(parent);
        }

        private void updateDoctorEnabled() {
            boolean isDoctor = ROLE_DOCTOR.equals(roleComboBox.getSelectedItem());
            doctorComboBox.setEnabled(isDoctor && doctorComboBox.getItemCount() > 0);
        }

        private void loadDoctorsAsync() {
            AsyncRunner.run(this, statusLabel, "正在加载在职医生列表…", doctorService::listAll, doctors -> {
                doctorComboBox.removeAllItems();
                for (Doctor doctor : doctors) {
                    if ("在职".equals(doctor.getStatus())) {
                        doctorComboBox.addItem(new DoctorItem(doctor.getDoctorId(),
                                value(doctor.getDoctorName()) + "（" + value(doctor.getDeptName()) + "·"
                                        + value(doctor.getTitle()) + "）"));
                    }
                }
                statusLabel.setText(" ");
                updateDoctorEnabled();
            }, okButton);
        }

        private void onCreate() {
            String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
            if (username.isEmpty()) {
                UiUtil.warn(this, "用户名不能为空");
                return;
            }
            String password = new String(passwordField.getPassword());
            if (password.isBlank() || password.length() < 6) {
                UiUtil.warn(this, "初始密码至少 6 位，且不能全为空白");
                return;
            }
            String role = (String) roleComboBox.getSelectedItem();
            DoctorItem doctor = (DoctorItem) doctorComboBox.getSelectedItem();
            if (ROLE_DOCTOR.equals(role) && doctor == null) {
                UiUtil.warn(this, "角色为“医生”时必须选择一个在职关联医生");
                return;
            }
            int operatorId = currentUserId();
            if (operatorId <= 0) {
                UiUtil.error(this, "登录状态已失效，请重新登录");
                return;
            }

            SysUser user = new SysUser();
            user.setUsername(username);
            user.setRole(role);
            user.setStatus(STATUS_ENABLED);
            user.setDoctorId(ROLE_DOCTOR.equals(role) ? doctor.doctorId : null);

            AsyncRunner.run(this, statusLabel, "正在创建用户…", () -> {
                userService.create(user, password, operatorId);
                return user;
            }, created -> {
                UiUtil.info(this, "用户“" + created.getUsername() + "”新增成功");
                confirmed = true;
                dispose();
            }, okButton, cancelButton, usernameField, passwordField, roleComboBox, doctorComboBox);
        }
    }
}
