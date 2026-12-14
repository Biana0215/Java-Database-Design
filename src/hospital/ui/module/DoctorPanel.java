package hospital.ui.module;

import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.SysUser;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 医生管理：异步真分页、科室/状态/关键词组合检索、防重复提交与后端权限校验。
 */
public class DoctorPanel extends JPanel {

    private static final String[] COLUMNS = {"编号", "姓名", "科室", "职称", "挂号费（元）", "电话", "状态"};
    private static final String[] TITLES = {"主任医师", "副主任医师", "主治医师", "住院医师"};
    private static final String[] STATUS_OPTIONS = {"全部状态", "在职", "离职"};
    private static final String ALL = "全部科室";
    private static final String STATUS_ACTIVE = "在职";
    private static final String STATUS_LEFT = "离职";

    private final DeptService deptService = new DeptService();
    private final DoctorService doctorService = new DoctorService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final JComboBox<DeptItem> deptCombo = new JComboBox<>();
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_OPTIONS);
    private final JTextField keywordField = new JTextField(14);
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton addButton = new JButton("新增");
    private final JButton editButton = new JButton("修改");
    private final JButton toggleButton = new JButton("在职/离职切换");
    private final JButton refreshButton = new JButton("刷新");
    private final PaginationBar paginationBar;

    private final List<Doctor> rows = new ArrayList<>();
    private List<Dept> cachedDepts = List.of();
    private boolean fillingDept;

    public DoctorPanel() {
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        paginationBar = new PaginationBar(20, (page, size) -> loadPage(page, size));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildBottomArea(), BorderLayout.SOUTH);

        installCenterRenderer();
        bindEvents();
        loadDeptsThenReload();
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        deptCombo.setPreferredSize(new Dimension(150, 32));
        statusCombo.setPreferredSize(new Dimension(108, 32));
        keywordField.putClientProperty("JTextField.placeholderText", "姓名 / 职称 / 电话");
        bar.add(new JLabel("科室："));
        bar.add(deptCombo);
        bar.add(new JLabel("状态："));
        bar.add(statusCombo);
        bar.add(new JLabel("关键词："));
        bar.add(keywordField);
        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton resetButton = new JButton("重置筛选");
        resetButton.addActionListener(e -> {
            fillingDept = true;
            try {
                if (deptCombo.getItemCount() > 0) deptCombo.setSelectedIndex(0);
                statusCombo.setSelectedIndex(0);
                keywordField.setText("");
            } finally {
                fillingDept = false;
            }
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        bar.add(resetButton);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("医生列表（调科后历史排班与报表仍归属原科室）"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(addButton);
        bar.add(editButton);
        bar.add(toggleButton);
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
        deptCombo.addActionListener(e -> {
            if (!fillingDept) {
                paginationBar.resetToFirstPage();
                loadPage(1, paginationBar.getPageSize());
            }
        });
        statusCombo.addActionListener(e -> {
            if (!fillingDept) {
                paginationBar.resetToFirstPage();
                loadPage(1, paginationBar.getPageSize());
            }
        });
        keywordField.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        addButton.addActionListener(e -> openEditor(null));
        editButton.addActionListener(e -> openEditor(selectedDoctor()));
        toggleButton.addActionListener(e -> toggleStatus());
        refreshButton.addActionListener(e -> loadDeptsThenReload());
    }

    private void loadDeptsThenReload() {
        int selectedBefore = selectedDeptId();
        paginationBar.setLoading(true, "正在加载科室与医生数据…");
        AsyncRunner.run(this, null, null, deptService::listAll, depts -> {
            cachedDepts = depts;
            fillingDept = true;
            try {
                deptCombo.removeAllItems();
                deptCombo.addItem(new DeptItem(-1, ALL));
                for (Dept dept : depts) {
                    String label = dept.getDeptName() + ("启用".equals(dept.getStatus()) ? "" : "（停用）");
                    DeptItem item = new DeptItem(dept.getDeptId(), label);
                    deptCombo.addItem(item);
                    if (dept.getDeptId() == selectedBefore) {
                        deptCombo.setSelectedItem(item);
                    }
                }
                if (deptCombo.getSelectedIndex() < 0 && deptCombo.getItemCount() > 0) {
                    deptCombo.setSelectedIndex(0);
                }
            } finally {
                fillingDept = false;
            }
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, refreshButton);
    }

    private void loadPage(int page, int pageSize) {
        Integer deptId = selectedDeptId() > 0 ? selectedDeptId() : null;
        String status = statusCombo.getSelectedIndex() == 0 ? null : (String) statusCombo.getSelectedItem();
        String keyword = keywordField.getText();
        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在查询医生列表…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> doctorService.searchPage(deptId, keyword, status, page, pageSize),
                this::renderPage,
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<Doctor> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (Doctor doctor : result.items()) {
            rows.add(doctor);
            data.add(new Object[]{
                    doctor.getDoctorId(),
                    value(doctor.getDoctorName()),
                    value(doctor.getDeptName()),
                    value(doctor.getTitle()),
                    doctor.getRegFee() == null ? null : doctor.getRegFee().setScale(2, RoundingMode.HALF_UP),
                    value(doctor.getPhone()),
                    value(doctor.getStatus())
            });
        }
        TableUtil.setEmptyText(table, "暂无符合条件的医生");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private void openEditor(Doctor doctor) {
        JTextField nameField = new JTextField(doctor == null ? "" : value(doctor.getDoctorName()), 16);
        JComboBox<DeptItem> deptBox = new JComboBox<>();
        JComboBox<String> titleBox = new JComboBox<>(TITLES);
        JTextField feeField = new JTextField(
                doctor == null || doctor.getRegFee() == null ? "" : doctor.getRegFee().toPlainString(), 16);
        JTextField phoneField = new JTextField(doctor == null ? "" : value(doctor.getPhone()), 16);

        int preselectDeptId = doctor == null ? selectedDeptId() : doctor.getDeptId();
        for (Dept dept : cachedDepts) {
            boolean enabled = "启用".equals(dept.getStatus());
            if (!enabled && (doctor == null || doctor.getDeptId() != dept.getDeptId())) {
                continue;
            }
            DeptItem item = new DeptItem(dept.getDeptId(), dept.getDeptName() + (enabled ? "" : "（已停用）"));
            deptBox.addItem(item);
            if (item.deptId == preselectDeptId) {
                deptBox.setSelectedItem(item);
            }
        }
        if (doctor != null && doctor.getTitle() != null) {
            titleBox.setSelectedItem(doctor.getTitle());
        }

        JPanel form = new JPanel(new GridLayout(5, 2, 8, 8));
        form.add(new JLabel("姓名："));
        form.add(nameField);
        form.add(new JLabel("所属科室："));
        form.add(deptBox);
        form.add(new JLabel("职称："));
        form.add(titleBox);
        form.add(new JLabel("挂号费（元）："));
        form.add(feeField);
        form.add(new JLabel("联系电话："));
        form.add(phoneField);

        int result = JOptionPane.showConfirmDialog(this, form,
                doctor == null ? "新增医生" : "修改医生",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }

        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            UiUtil.warn(this, "医生姓名不能为空");
            return;
        }
        DeptItem deptItem = (DeptItem) deptBox.getSelectedItem();
        if (deptItem == null) {
            UiUtil.warn(this, "请选择所属科室");
            return;
        }
        BigDecimal fee;
        try {
            fee = new BigDecimal(feeField.getText().trim());
        } catch (Exception e) {
            UiUtil.warn(this, "挂号费必须填写合法数字");
            return;
        }
        if (fee.compareTo(BigDecimal.ZERO) <= 0) {
            UiUtil.warn(this, "挂号费必须大于 0");
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        if (doctor != null && doctor.getDeptId() != deptItem.deptId) {
            if (!UiUtil.confirm(this, "确认将医生“" + name + "”调科至“" + deptItem.deptName + "”？\n"
                    + "说明：历史排班和报表仍归属原科室，原科室旧排班将暂停受理新挂号。")) {
                return;
            }
        }

        Doctor target = new Doctor();
        if (doctor != null) {
            target.setDoctorId(doctor.getDoctorId());
            target.setStatus(doctor.getStatus());
        }
        target.setDoctorName(name);
        target.setDeptId(deptItem.deptId);
        target.setTitle((String) titleBox.getSelectedItem());
        target.setRegFee(fee.setScale(2, RoundingMode.HALF_UP));
        String phone = phoneField.getText() == null ? "" : phoneField.getText().trim();
        target.setPhone(phone.isEmpty() ? null : phone);

        boolean isCreate = doctor == null;
        AsyncRunner.run(this, null, null, () -> {
            if (isCreate) {
                doctorService.create(target, operatorId);
            } else {
                doctorService.update(target, operatorId);
            }
            return target;
        }, saved -> {
            UiUtil.info(this, isCreate ? "医生新增成功" : "医生信息已保存");
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, addButton, editButton, toggleButton, refreshButton);
    }

    private void toggleStatus() {
        Doctor doctor = selectedDoctor();
        if (doctor == null) {
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }
        boolean active = STATUS_ACTIVE.equals(doctor.getStatus());
        String targetStatus = active ? STATUS_LEFT : STATUS_ACTIVE;
        String message = active
                ? "确认将医生“" + value(doctor.getDoctorName()) + "”置为离职？\n离职后不再出现在新排班中，已有历史记录保留。"
                : "确认将医生“" + value(doctor.getDoctorName()) + "”恢复为在职？\n恢复后可按科室重新排班。";
        if (!UiUtil.confirm(this, message)) {
            return;
        }
        AsyncRunner.run(this, null, null, () -> {
            doctorService.changeStatus(doctor.getDoctorId(), targetStatus, operatorId);
            return targetStatus;
        }, st -> {
            UiUtil.info(this, "医生状态已改为" + st);
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, addButton, editButton, toggleButton, refreshButton);
    }

    private void updateButtons() {
        Doctor doctor = selectedDoctor();
        boolean selected = doctor != null;
        editButton.setEnabled(selected);
        toggleButton.setEnabled(selected);
        toggleButton.setText(selected
                ? (STATUS_ACTIVE.equals(doctor.getStatus()) ? "设为离职" : "恢复在职")
                : "在职/离职切换");
    }

    private int selectedDeptId() {
        DeptItem item = (DeptItem) deptCombo.getSelectedItem();
        return item == null ? -1 : item.deptId;
    }

    private Doctor selectedDoctor() {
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

    private static final class DeptItem {
        private final int deptId;
        private final String deptName;

        private DeptItem(int deptId, String deptName) {
            this.deptId = deptId;
            this.deptName = deptName == null ? "" : deptName;
        }

        @Override
        public String toString() {
            return deptName;
        }
    }
}
