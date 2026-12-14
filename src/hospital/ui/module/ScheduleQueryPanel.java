package hospital.ui.module;

import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.Schedule;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.service.ScheduleService;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;
import hospital.ui.module.dialog.SlotDetailDialog;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 排班查询：使用单 SQL 聚合分页替代原版 31 次串行远端 N+1 查询，支持日期范围、科室、医生与状态组合检索。
 */
public class ScheduleQueryPanel extends JPanel {

    private static final String[] COLUMNS = {"排班号", "科室", "医生", "职称", "出诊日期", "时段",
            "放号总数", "剩余可挂", "已挂数", "状态"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String ALL = "全部";

    private final DeptService deptService = new DeptService();
    private final DoctorService doctorService = new DoctorService();
    private final ScheduleService scheduleService = new ScheduleService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();
    private final AsyncRunner.SerialLoader doctorLoader = new AsyncRunner.SerialLoader();

    private final JComboBox<DeptItem> deptCombo = new JComboBox<>();
    private final DateSpinner fromSpinner = new DateSpinner(LocalDate.now());
    private final DateSpinner toSpinner = new DateSpinner(LocalDate.now().plusDays(3));
    private final JComboBox<DoctorItem> doctorCombo = new JComboBox<>();
    private final JComboBox<String> statusCombo = new JComboBox<>(new String[]{ALL, "正常", "停诊"});
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton slotButton = new JButton("查看号源");
    private final PaginationBar paginationBar;

    private final List<Schedule> rows = new ArrayList<>();
    private boolean fillingDept;
    private boolean fillingDoctor;

    public ScheduleQueryPanel() {
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        paginationBar = new PaginationBar(20, (page, size) -> loadPage(page, size));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildBottomArea(), BorderLayout.SOUTH);

        installRowRenderer();
        bindEvents();
        initCombosAsync();
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        deptCombo.setPreferredSize(new Dimension(138, 32));
        doctorCombo.setPreferredSize(new Dimension(150, 32));
        statusCombo.setPreferredSize(new Dimension(92, 32));

        bar.add(new JLabel("科室："));
        bar.add(deptCombo);
        bar.add(new JLabel("医生："));
        bar.add(doctorCombo);
        bar.add(new JLabel("日期："));
        bar.add(fromSpinner);
        bar.add(new JLabel("至"));
        bar.add(toSpinner);
        bar.add(new JLabel("状态："));
        bar.add(statusCombo);

        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton resetButton = new JButton("重置筛选");
        resetButton.addActionListener(e -> {
            fillingDept = true;
            fillingDoctor = true;
            try {
                if (deptCombo.getItemCount() > 0) deptCombo.setSelectedIndex(0);
                if (doctorCombo.getItemCount() > 0) doctorCombo.setSelectedIndex(0);
                statusCombo.setSelectedIndex(0);
                fromSpinner.setLocalDate(LocalDate.now());
                toSpinner.setLocalDate(LocalDate.now().plusDays(3));
            } finally {
                fillingDept = false;
                fillingDoctor = false;
            }
            loadDoctorsThenReload();
        });
        bar.add(queryButton);
        bar.add(resetButton);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("排班查询结果（双击或点击「查看号源」查看明细）"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(slotButton);
        bottom.add(bar, BorderLayout.SOUTH);
        return bottom;
    }

    private void bindEvents() {
        deptCombo.addActionListener(e -> {
            if (!fillingDept) {
                loadDoctorsThenReload();
            }
        });
        doctorCombo.addActionListener(e -> {
            if (!fillingDoctor) {
                paginationBar.resetToFirstPage();
                loadPage(1, paginationBar.getPageSize());
            }
        });
        statusCombo.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                slotButton.setEnabled(selectedSchedule() != null);
            }
        });
        slotButton.addActionListener(e -> {
            Schedule schedule = selectedSchedule();
            if (schedule != null) {
                new SlotDetailDialog(this, schedule).setVisible(true);
            }
        });
    }

    private void installRowRenderer() {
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

    private void initCombosAsync() {
        paginationBar.setLoading(true, "正在加载科室、医生与排班…");
        record InitBundle(List<Dept> depts, List<Doctor> doctors) {}
        AsyncRunner.run(this, null, null,
                () -> new InitBundle(deptService.listEnabled(), doctorService.listAll()),
                bundle -> {
                    fillingDept = true;
                    fillingDoctor = true;
                    try {
                        deptCombo.removeAllItems();
                        deptCombo.addItem(new DeptItem(-1, ALL));
                        for (Dept dept : bundle.depts()) {
                            deptCombo.addItem(new DeptItem(dept.getDeptId(), dept.getDeptName()));
                        }
                        deptCombo.setSelectedIndex(0);

                        doctorCombo.removeAllItems();
                        doctorCombo.addItem(new DoctorItem(-1, ALL));
                        for (Doctor doc : bundle.doctors()) {
                            doctorCombo.addItem(new DoctorItem(doc.getDoctorId(),
                                    value(doc.getDoctorName()) + "（" + value(doc.getTitle()) + "）"));
                        }
                        doctorCombo.setSelectedIndex(0);
                    } finally {
                        fillingDept = false;
                        fillingDoctor = false;
                    }
                    loadPage(1, paginationBar.getPageSize());
                });
    }

    private void loadDoctorsThenReload() {
        int deptId = selectedDeptId();
        doctorLoader.load(this, null,
                () -> deptId > 0 ? doctorService.listByDept(deptId) : doctorService.listAll(),
                doctors -> {
                    fillingDoctor = true;
                    try {
                        doctorCombo.removeAllItems();
                        doctorCombo.addItem(new DoctorItem(-1, ALL));
                        for (Doctor doc : doctors) {
                            doctorCombo.addItem(new DoctorItem(doc.getDoctorId(),
                                    value(doc.getDoctorName()) + "（" + value(doc.getTitle()) + "）"));
                        }
                        doctorCombo.setSelectedIndex(0);
                    } finally {
                        fillingDoctor = false;
                    }
                    paginationBar.resetToFirstPage();
                    loadPage(1, paginationBar.getPageSize());
                },
                err -> UiUtil.showThrowable(this, err));
    }

    private void loadPage(int page, int pageSize) {
        LocalDate from = fromSpinner.getLocalDate();
        LocalDate to = toSpinner.getLocalDate();
        if (from.isAfter(to)) {
            UiUtil.warn(this, "起始日期不能晚于结束日期");
            return;
        }
        Integer deptId = selectedDeptId() > 0 ? selectedDeptId() : null;
        Integer doctorId = selectedDoctorId() > 0 ? selectedDoctorId() : null;
        String status = (String) statusCombo.getSelectedItem();
        String statusFilter = ALL.equals(status) ? null : status;

        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在查询排班信息…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> scheduleService.searchPage(deptId, from, to, doctorId, statusFilter, page, pageSize),
                this::renderPage,
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<Schedule> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (Schedule s : result.items()) {
            rows.add(s);
            data.add(new Object[]{
                    s.getScheduleId(),
                    value(s.getDeptName()),
                    value(s.getDoctorName()),
                    value(s.getDoctorTitle()),
                    format(s.getWorkDate()),
                    value(s.getPeriod()),
                    s.getSlotTotal(),
                    s.getAvailableCount() == null ? 0 : s.getAvailableCount(),
                    s.getBookedCount() == null ? 0 : s.getBookedCount(),
                    value(s.getStatus())
            });
        }
        TableUtil.setEmptyText(table, "所选条件下暂无排班");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        slotButton.setEnabled(selectedSchedule() != null);
    }

    private int selectedDeptId() {
        DeptItem item = (DeptItem) deptCombo.getSelectedItem();
        return item == null ? -1 : item.deptId;
    }

    private int selectedDoctorId() {
        DoctorItem item = (DoctorItem) doctorCombo.getSelectedItem();
        return item == null ? -1 : item.doctorId;
    }

    private Schedule selectedSchedule() {
        int index = TableUtil.getSelectedRowModelIndex(table);
        if (index < 0 || index >= rows.size()) {
            return null;
        }
        return rows.get(index);
    }

    private static String format(LocalDate date) {
        return date == null ? "" : date.format(DATE_FORMAT);
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }

    private record DeptItem(int deptId, String deptName) {
        @Override
        public String toString() {
            return deptName;
        }
    }

    private record DoctorItem(int doctorId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }
}
