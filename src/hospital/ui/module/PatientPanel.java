package hospital.ui.module;

import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.service.PatientService;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;
import hospital.ui.module.dialog.PatientEditDialog;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 患者管理：双库真分页、异步检索、支持姓名/证件号/电话/住址模糊查及性别筛选。
 */
public class PatientPanel extends JPanel {

    private static final String[] COLUMNS = {"编号", "姓名", "性别", "出生日期", "证件号",
            "电话", "住址", "建档时间"};
    private static final String[] GENDERS = {"全部性别", "男", "女"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final PatientService patientService = new PatientService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final JTextField keywordField = new JTextField(18);
    private final JComboBox<String> genderCombo = new JComboBox<>(GENDERS);
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton addButton = new JButton("新增");
    private final JButton editButton = new JButton("修改");
    private final JButton refreshButton = new JButton("刷新");
    private final PaginationBar paginationBar;

    private final List<Patient> rows = new ArrayList<>();
    private JScrollPane tableScroll;

    public PatientPanel() {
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
        keywordField.putClientProperty("JTextField.placeholderText", "姓名 / 证件号 / 电话 / 住址");
        keywordField.setToolTipText("按姓名、证件号、电话或住址模糊搜索");
        genderCombo.setPreferredSize(new Dimension(104, 32));
        bar.add(new JLabel("关键词："));
        bar.add(keywordField);
        bar.add(new JLabel("性别："));
        bar.add(genderCombo);
        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton resetButton = new JButton("重置筛选");
        resetButton.addActionListener(e -> {
            keywordField.setText("");
            genderCombo.setSelectedIndex(0);
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        bar.add(resetButton);
        return bar;
    }

    private JScrollPane buildTableArea() {
        int[] widths = {60, 88, 56, 108, 134, 126, 170, 158};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        tableScroll = new JScrollPane(table);
        tableScroll.setBorder(UiTheme.tableTitle("患者档案"));
        return tableScroll;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(addButton);
        bar.add(editButton);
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
        genderCombo.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        keywordField.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        addButton.addActionListener(e -> openEditor(null));
        editButton.addActionListener(e -> openEditor(selectedPatient()));
        refreshButton.addActionListener(e -> loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize()));
    }

    private void loadPage(int page, int pageSize) {
        String keyword = keywordField.getText();
        String gender = genderCombo.getSelectedIndex() == 0 ? null : (String) genderCombo.getSelectedItem();
        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在查询患者档案…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> patientService.searchPage(keyword, gender, page, pageSize),
                this::renderPage,
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<Patient> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (Patient patient : result.items()) {
            rows.add(patient);
            data.add(new Object[]{
                    patient.getPatientId(),
                    value(patient.getPatientName()),
                    value(patient.getGender()),
                    format(patient.getBirthDate()),
                    value(patient.getIdCard()),
                    value(patient.getPhone()),
                    value(patient.getAddress()),
                    format(patient.getCreateTime())
            });
        }
        TableUtil.setEmptyText(table, "暂无符合条件的患者档案");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        setTableTitle("患者档案（共 " + result.totalCount() + " 条）");
        updateButtons();
    }

    private void openEditor(Patient patient) {
        PatientEditDialog dialog = new PatientEditDialog(this, patient);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            loadPage(patient == null ? 1 : paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }
    }

    private void updateButtons() {
        editButton.setEnabled(selectedPatient() != null);
    }

    private Patient selectedPatient() {
        int index = TableUtil.getSelectedRowModelIndex(table);
        if (index < 0 || index >= rows.size()) {
            return null;
        }
        return rows.get(index);
    }

    private void setTableTitle(String title) {
        if (tableScroll != null) {
            tableScroll.setBorder(UiTheme.tableTitle(title));
        }
    }

    private static String format(LocalDate date) {
        return date == null ? "" : date.format(DATE_FORMAT);
    }

    private static String format(LocalDateTime time) {
        return time == null ? "" : time.format(TIME_FORMAT);
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}
