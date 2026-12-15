package hospital.ui.module;

import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.SysUser;
import hospital.service.DoctorService;
import hospital.service.PatientService;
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

    private static final String[] COLUMNS = {"编号", "用户名", "角色", "关联档案", "状态"};
    private static final String[] ROLES = {"患者", "医生", "管理员", "院内代办"};
    private static final String[] ROLE_FILTER = {"全部角色", "患者", "医生", "管理员", "院内代办"};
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
    private final JButton roleButton = new JButton("修改角色");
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
        scrollPane.setBorder(UiTheme.tableTitle("账号列表 · 患者账号仅可关联本人的就诊档案"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(addButton);
        bar.add(renameButton);
        bar.add(roleButton);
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
        addButton.addActionListener(e -> openAccountDialog(null));
        roleButton.addActionListener(e -> {
            SysUser target = selectedUser();
            if (target != null) openAccountDialog(target);
        });
        renameButton.addActionListener(e -> rename());
        toggleButton.addActionListener(e -> toggleStatus());
        resetButton.addActionListener(e -> resetPassword());
        refreshButton.addActionListener(e -> loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize()));
    }

    private void loadPage(int page, int pageSize) {
        String keyword = keywordField.getText();
        String role = roleCombo.getSelectedIndex() == 0 ? null : roleCode((String) roleCombo.getSelectedItem());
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
                    roleText(user.getRole()),
                    user.getPatientId() != null ? "患者 #" + user.getPatientId()
                            : value(user.getDoctorName()).isEmpty() ? NONE : user.getDoctorName(),
                    value(user.getStatus())
            });
        }
        TableUtil.setEmptyText(table, "暂无符合条件的账号");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private static String roleText(String role) {
        return "挂号员".equals(role) ? "院内代办" : role;
    }

    private static String roleCode(String label) {
        return "院内代办".equals(label) ? "挂号员" : label;
    }

    private void openAccountDialog(SysUser target) {
        AccountEditor dialog = new AccountEditor(this, target);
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
        }, addButton, renameButton, roleButton, toggleButton, resetButton, refreshButton);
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
        }, addButton, renameButton, roleButton, toggleButton, resetButton, refreshButton);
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
                    addButton, renameButton, roleButton, toggleButton, resetButton, refreshButton);
            return;
        }
    }

    private void updateButtons() {
        SysUser user = selectedUser();
        boolean selected = user != null;
        boolean isBuiltInAdmin = selected && "admin".equalsIgnoreCase(user.getUsername());
        boolean isSelf = selected && user.getUserId() == currentUserId();
        roleButton.setEnabled(selected && !isBuiltInAdmin && !isSelf);
        renameButton.setEnabled(selected && !isBuiltInAdmin);
        toggleButton.setEnabled(selected && !isBuiltInAdmin && !isSelf);
        resetButton.setEnabled(selected && !isBuiltInAdmin && !isSelf);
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

    private final class AccountEditor extends JDialog {
        private final SysUser target;
        private final int operatorId = currentUserId();
        private final JTextField username = new JTextField(16);
        private final JPasswordField password = new JPasswordField(16);
        private final JComboBox<String> roles = new JComboBox<>(ROLES);
        private final JComboBox<DoctorItem> doctors = new JComboBox<>();
        private final JTextField patientNumber = new JTextField(16);
        private final JLabel hint = new JLabel(" ");
        private final JButton ok = new JButton("保存");
        private final JButton cancel = new JButton("取消");
        private boolean confirmed;
        private boolean loadingDoctors;

        AccountEditor(Component parent, SysUser target) {
            super(SwingUtilities.getWindowAncestor(parent), target == null ? "新增用户" : "修改角色", ModalityType.APPLICATION_MODAL);
            this.target = target;
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            JPanel root = new JPanel(new BorderLayout(0, 12));
            root.setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));
            setContentPane(root);
            JPanel form = new JPanel(new GridLayout(0, 2, 10, 10));
            form.add(new JLabel("用户名"));
            form.add(username);
            if (target == null) {
                username.putClientProperty("JTextField.placeholderText", "最多 30 字节");
                password.putClientProperty("JTextField.placeholderText", "至少 6 位");
                form.add(new JLabel("初始密码"));
                form.add(password);
            } else {
                username.setText(target.getUsername());
                username.setEditable(false);
                roles.setSelectedItem(roleText(target.getRole()));
                if (target.getPatientId() != null) patientNumber.setText(target.getPatientId().toString());
            }
            form.add(new JLabel("账号角色"));
            form.add(roles);
            form.add(new JLabel("关联医生"));
            form.add(doctors);
            form.add(new JLabel("患者档案编号"));
            patientNumber.putClientProperty("JTextField.placeholderText", "见「患者管理」中的编号");
            form.add(patientNumber);
            root.add(form, BorderLayout.NORTH);
            hint.setForeground(UiTheme.TEXT_MUTED);
            root.add(hint, BorderLayout.CENTER);
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            actions.add(cancel);
            actions.add(ok);
            ok.setBackground(UiTheme.PRIMARY);
            ok.setForeground(Color.WHITE);
            root.add(actions, BorderLayout.SOUTH);
            getRootPane().setDefaultButton(ok);
            cancel.addActionListener(e -> dispose());
            ok.addActionListener(e -> onSave());
            roles.addActionListener(e -> updateFields());
            UiTheme.styleControls(root);
            updateFields();
            setResizable(false);
            setSize(510, target == null ? 395 : 350);
            setLocationRelativeTo(parent);
        }

        private boolean isConfirmed() { return confirmed; }

        private void updateFields() {
            boolean doctor = ROLE_DOCTOR.equals(roles.getSelectedItem());
            boolean patient = "患者".equals(roles.getSelectedItem());
            doctors.setEnabled(doctor && doctors.getItemCount() > 0);
            patientNumber.setEnabled(patient);
            ok.setEnabled(!doctor || doctors.getItemCount() > 0);
            hint.setText(patient ? "请先核验就诊人身份。一个档案仅可绑定一个患者账号。"
                    : doctor ? "请选择该账号对应的在职医生。" : "切换后将解除原档案关联，历史记录保留。");
            if (doctor && !loadingDoctors && doctors.getItemCount() == 0) {
                loadingDoctors = true;
                hint.setText("正在加载医生…");
                AsyncRunner.run(this, hint, null, doctorService::listAll, list -> {
                    for (Doctor d : list) {
                        if (!"在职".equals(d.getStatus())) continue;
                        DoctorItem item = new DoctorItem(d.getDoctorId(), d.getDoctorName() + " · " + d.getDeptName() + " #" + d.getDoctorId());
                        doctors.addItem(item);
                        if (target != null && Integer.valueOf(d.getDoctorId()).equals(target.getDoctorId())) doctors.setSelectedItem(item);
                    }
                    if (ROLE_DOCTOR.equals(roles.getSelectedItem())) {
                        if (doctors.getItemCount() > 0) updateFields();
                        else hint.setText("暂无在职医生，请先维护医生资料。");
                    }
                }, () -> loadingDoctors = false);
            }
        }

        private void onSave() {
            String role = roleCode((String) roles.getSelectedItem());
            String name = username.getText().trim();
            String pass = new String(password.getPassword());
            DoctorItem doctor = (DoctorItem) doctors.getSelectedItem();
            Integer doctorId = ROLE_DOCTOR.equals(role) && doctor != null ? doctor.doctorId : null;
            if ("患者".equals(role)) {
                int id;
                try {
                    id = Integer.parseInt(patientNumber.getText().trim());
                    if (id <= 0) throw new NumberFormatException();
                } catch (NumberFormatException ex) {
                    UiUtil.warn(this, "请填写有效的患者档案编号");
                    return;
                }
                AsyncRunner.run(this, hint, "正在核对档案…", () -> new PatientService().get(id), profile -> {
                    if (UiUtil.confirm(this, "确认已核验身份并将账号「" + name + "」关联到患者 #" + id
                            + "（" + profile.getPatientName() + "）？\n该账号将能查看并操作此档案的挂号单。")) {
                        save(name, pass, role, null, id);
                    } else updateFields();
                }, ok, cancel, roles, username, password, patientNumber);
            } else if (UiUtil.confirm(this, "确认将账号「" + name + "」设为「" + roleText(role) + "」"
                    + (doctorId == null ? "" : "，关联 " + doctor) + "？")) {
                save(name, pass, role, doctorId, null);
            }
        }

        private void save(String name, String pass, String role, Integer doctorId, Integer patientId) {
            setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
            AsyncRunner.run(this, hint, "正在保存…", () -> {
                if (target == null) {
                    SysUser user = new SysUser(0, name, null, role, doctorId, STATUS_ENABLED);
                    user.setPatientId(patientId);
                    userService.create(user, pass, operatorId);
                } else {
                    userService.changeRole(target.getUserId(), role, doctorId, patientId, operatorId);
                }
                return true;
            }, success -> {
                confirmed = true;
                UiUtil.info(this, target == null ? "账号已创建" : "角色与关联档案已更新，请通知该用户重新登录。");
                dispose();
            }, () -> setDefaultCloseOperation(DISPOSE_ON_CLOSE), ok, cancel, roles, doctors, patientNumber, username, password);
        }
    }
}
