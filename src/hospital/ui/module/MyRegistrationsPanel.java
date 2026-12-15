package hospital.ui.module;

import hospital.entity.Registration;
import hospital.service.ChargeService;
import hospital.service.RegistrationService;
import hospital.ui.Session;
import hospital.ui.common.*;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 患者工作区。查询与提交只传登录账号，由业务层解析本人档案。 */
public final class MyRegistrationsPanel extends JPanel {
    private final int userId = Session.getCurrentUser().getUserId();
    private final RegistrationService registrations = new RegistrationService();
    private final ChargeService charges = new ChargeService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();
    private final JComboBox<String> status = new JComboBox<>(new String[]{"全部状态", "已挂号", "已就诊", "已退号"});
    private final JButton refresh = new JButton("刷新");
    private final JButton detail = new JButton("查看明细");
    private final JButton refund = new JButton("退号");
    private final JButton pay = new JButton("模拟缴费");
    private final JTable table = TableUtil.createReadOnlyTable(new String[]{
            "挂号单号", "就诊日期", "时段", "科室", "医生", "序号", "挂号费（元）", "挂号状态", "缴费状态"});
    private final PaginationBar pages = new PaginationBar(20, this::load);
    private List<Registration> rows = List.of();
    private boolean submitting;

    public MyRegistrationsPanel() {
        super(new BorderLayout(0, 12));
        setOpaque(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        actions.add(status);
        actions.add(refresh);
        actions.add(detail);
        actions.add(refund);
        actions.add(pay);
        pay.setBackground(UiTheme.PRIMARY);
        pay.setForeground(Color.WHITE);
        add(actions, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(UiTheme.tableTitle("本人挂号记录"));
        add(scroll, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        JLabel note = new JLabel("课程演示 · 缴费和退费仅更新系统记录，不会发生真实扣款或转账。");
        note.setForeground(UiTheme.TEXT_MUTED);
        footer.add(note, BorderLayout.NORTH);
        footer.add(pages, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);
        status.addActionListener(e -> load(1, pages.getPageSize()));
        refresh.addActionListener(e -> load(pages.getCurrentPage(), pages.getPageSize()));
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        detail.addActionListener(e -> {
            Registration r = selected();
            if (r != null) RegistrationDetailDialog.show(this, r.getRegId());
        });
        pay.addActionListener(e -> pay());
        refund.addActionListener(e -> refund());
        updateButtons();
    }

    public void refresh() {
        if (status.getSelectedIndex() != 0) status.setSelectedIndex(0);
        else load(1, pages.getPageSize());
    }

    private void load(int page, int size) {
        if (submitting) return;
        String filter = status.getSelectedIndex() == 0 ? null : (String) status.getSelectedItem();
        loader.load(this, () -> {
            rows = List.of();
            TableUtil.clearRows(table);
            updateButtons();
            TableUtil.setEmptyText(table, "正在查询本人记录…");
            pages.setLoading(true, "正在加载…");
        }, () -> registrations.searchOwnPage(userId, filter, page, size), result -> {
            rows = result.items();
            List<Object[]> data = new ArrayList<>();
            for (Registration r : rows) {
                String state = "停诊".equals(r.getScheduleStatus()) && "已挂号".equals(r.getStatus())
                        ? "停诊待退号" : r.getStatus();
                data.add(new Object[]{r.getRegId(), r.getWorkDate(), r.getPeriod(), r.getDeptName(),
                        r.getDoctorName(), r.getSlotSeqNo(), r.getRegFee(), state,
                        r.getChargeStatus() == null ? "未收费" : r.getChargeStatus()});
            }
            TableUtil.setEmptyText(table, "暂无符合条件的挂号记录");
            TableUtil.fillRows(table, data);
            pages.update(result);
            if (!rows.isEmpty()) table.setRowSelectionInterval(0, 0);
            updateButtons();
        }, err -> {
            TableUtil.setEmptyText(table, "查询失败，请刷新重试");
            pages.setError(AsyncRunner.resolveMessage(err));
        });
    }

    private Registration selected() {
        int i = TableUtil.getSelectedRowModelIndex(table);
        return i < 0 || i >= rows.size() ? null : rows.get(i);
    }

    private void updateButtons() {
        Registration r = selected();
        boolean ready = !submitting && r != null;
        detail.setEnabled(ready);
        refund.setEnabled(ready && "已挂号".equals(r.getStatus()) && r.getWorkDate() != null
                && !r.getWorkDate().isBefore(LocalDate.now()));
        pay.setEnabled(ready && !"已退号".equals(r.getStatus()) && r.getChargeStatus() == null
                && !"停诊".equals(r.getScheduleStatus()));
    }

    private void pay() {
        Registration r = selected();
        if (r == null || submitting) return;
        Object method = JOptionPane.showInputDialog(this,
                "挂号单 #" + r.getRegId() + "，应付 " + r.getRegFee() + " 元。\n选择模拟支付方式，本次操作不会扣款。",
                "模拟缴费", JOptionPane.QUESTION_MESSAGE, null, new String[]{"微信", "支付宝", "银行卡"}, "微信");
        if (method == null) return;
        submit(() -> {
            int id = charges.charge(r.getRegId(), method.toString(), userId);
            return "模拟缴费成功，收费单号 #" + id;
        });
    }

    private void refund() {
        Registration r = selected();
        if (r == null || submitting) return;
        String reason = JOptionPane.showInputDialog(this, "确认退掉挂号单 #" + r.getRegId()
                + "？如已缴费将同步模拟退费。\n请填写退号原因：");
        if (reason == null) return;
        submit(() -> {
            var result = registrations.refundWithResult(r.getRegId(), userId, reason);
            return result.chargeRefunded() ? "退号成功，已模拟退费 " + result.refundedAmount() + " 元。" : "退号成功。";
        });
    }

    private void submit(Supplier<String> action) {
        submitting = true;
        updateButtons();
        pages.setLoading(true, "正在提交…");
        AsyncRunner.run(this, null, null, action, message -> UiUtil.info(this, message), () -> {
            submitting = false;
            load(pages.getCurrentPage(), pages.getPageSize());
        }, table, status, refresh);
    }
}
