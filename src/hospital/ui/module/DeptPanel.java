package hospital.ui.module;

import hospital.entity.Dept;
import hospital.entity.PageResult;
import hospital.entity.SysUser;
import hospital.service.DeptService;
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
import java.util.ArrayList;
import java.util.List;

/**
 * 科室管理：异步搜索分页、状态筛选、防重复提交与后端管理员权限校验。
 */
public class DeptPanel extends JPanel {

    private static final String[] COLUMNS = {"编号", "科室名", "电话", "位置", "状态"};
    private static final String[] STATUS_FILTER = {"全部状态", "启用", "停用"};
    private static final String STATUS_ENABLED = "启用";
    private static final String STATUS_DISABLED = "停用";

    private final DeptService deptService = new DeptService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final JTextField keywordField = new JTextField(16);
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_FILTER);
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton addButton = new JButton("新增");
    private final JButton editButton = new JButton("修改");
    private final JButton toggleButton = new JButton("启用/停用");
    private final JButton refreshButton = new JButton("刷新");
    private final PaginationBar paginationBar;

    private final List<Dept> rows = new ArrayList<>();

    public DeptPanel() {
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
        keywordField.putClientProperty("JTextField.placeholderText", "科室名称 / 位置 / 电话");
        statusCombo.setPreferredSize(new Dimension(108, 32));
        bar.add(new JLabel("关键词："));
        bar.add(keywordField);
        bar.add(new JLabel("状态："));
        bar.add(statusCombo);
        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton resetButton = new JButton("重置筛选");
        resetButton.addActionListener(e -> {
            keywordField.setText("");
            statusCombo.setSelectedIndex(0);
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        bar.add(resetButton);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("科室列表（停用后暂停新增排班和新挂号，已有数据保留）"));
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
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        keywordField.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        statusCombo.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        addButton.addActionListener(e -> openEditor(null));
        editButton.addActionListener(e -> openEditor(selectedDept()));
        toggleButton.addActionListener(e -> toggleStatus());
        refreshButton.addActionListener(e -> loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize()));
    }

    private void loadPage(int page, int pageSize) {
        String keyword = keywordField.getText();
        String status = statusCombo.getSelectedIndex() == 0 ? null : (String) statusCombo.getSelectedItem();
        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在加载科室列表…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> deptService.searchPage(keyword, status, page, pageSize),
                this::renderPage,
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<Dept> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (Dept dept : result.items()) {
            rows.add(dept);
            data.add(new Object[]{
                    dept.getDeptId(),
                    value(dept.getDeptName()),
                    value(dept.getDeptPhone()),
                    value(dept.getLocation()),
                    value(dept.getStatus())
            });
        }
        TableUtil.setEmptyText(table, "暂无符合条件的科室");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private void openEditor(Dept dept) {
        JTextField nameField = new JTextField(dept == null ? "" : value(dept.getDeptName()), 18);
        JTextField phoneField = new JTextField(dept == null ? "" : value(dept.getDeptPhone()), 18);
        JTextField locationField = new JTextField(dept == null ? "" : value(dept.getLocation()), 18);

        JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
        form.add(new JLabel("科室名："));
        form.add(nameField);
        form.add(new JLabel("联系电话："));
        form.add(phoneField);
        form.add(new JLabel("诊区位置："));
        form.add(locationField);

        int result = JOptionPane.showConfirmDialog(this, form,
                dept == null ? "新增科室" : "修改科室",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }

        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            UiUtil.warn(this, "科室名称不能为空");
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        Dept target = new Dept();
        if (dept != null) {
            target.setDeptId(dept.getDeptId());
        }
        target.setDeptName(name);
        String phone = phoneField.getText() == null ? "" : phoneField.getText().trim();
        String location = locationField.getText() == null ? "" : locationField.getText().trim();
        target.setDeptPhone(phone.isEmpty() ? null : phone);
        target.setLocation(location.isEmpty() ? null : location);

        boolean isCreate = dept == null;
        AsyncRunner.run(this, null, null, () -> {
            if (isCreate) {
                deptService.create(target, operatorId);
            } else {
                deptService.update(target, operatorId);
            }
            return target;
        }, saved -> {
            UiUtil.info(this, isCreate ? "科室新增成功" : "科室信息已保存");
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, addButton, editButton, toggleButton, refreshButton);
    }

    private void toggleStatus() {
        Dept dept = selectedDept();
        if (dept == null) {
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }
        boolean enabled = STATUS_ENABLED.equals(dept.getStatus());
        String targetStatus = enabled ? STATUS_DISABLED : STATUS_ENABLED;
        String message = enabled
                ? "确认停用科室“" + value(dept.getDeptName()) + "”？\n停用后该科室暂停新增排班与新挂号，历史单据不受影响。"
                : "确认启用科室“" + value(dept.getDeptName()) + "”？\n启用后该科室可正常排班与挂号。";
        if (!UiUtil.confirm(this, message)) {
            return;
        }

        AsyncRunner.run(this, null, null, () -> {
            deptService.changeStatus(dept.getDeptId(), targetStatus, operatorId);
            return targetStatus;
        }, st -> {
            UiUtil.info(this, "科室已" + st);
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }, addButton, editButton, toggleButton, refreshButton);
    }

    private void updateButtons() {
        Dept dept = selectedDept();
        boolean selected = dept != null;
        editButton.setEnabled(selected);
        toggleButton.setEnabled(selected);
        toggleButton.setText(selected
                ? (STATUS_ENABLED.equals(dept.getStatus()) ? "停用" : "启用")
                : "启用/停用");
    }

    private Dept selectedDept() {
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
}
