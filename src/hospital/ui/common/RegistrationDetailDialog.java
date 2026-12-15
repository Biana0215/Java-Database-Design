package hospital.ui.common;

import hospital.entity.Registration;
import hospital.service.RegistrationService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 挂号单完整审计明细弹窗（简洁浅色 FlatLaf 风格）：
 * 异步加载挂号、收费、改价留痕与退号/退费审计记录，支持一键复制摘要。
 */
public final class RegistrationDetailDialog extends JDialog {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JLabel statusLabel = new JLabel("正在查询单据审计明细…");
    private final JTextArea detailArea = new JTextArea();
    private final JButton copyButton = new JButton("复制明细");

    private RegistrationDetailDialog(Component parent, int regId) {
        super(SwingUtilities.getWindowAncestor(parent), "挂号单明细 #" + regId, ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout(0, 8));
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 14, 20));
        setContentPane(root);

        statusLabel.setForeground(UiTheme.TEXT_MUTED);
        root.add(statusLabel, BorderLayout.NORTH);

        detailArea.setEditable(false);
        detailArea.setLineWrap(true);
        detailArea.setWrapStyleWord(true);
        detailArea.setFont(UiTheme.font(Font.PLAIN, 14));
        detailArea.setBackground(UiTheme.ZEBRA);
        detailArea.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JScrollPane scroll = new JScrollPane(detailArea);
        scroll.setBorder(BorderFactory.createLineBorder(UiTheme.DIVIDER, 1, true));
        root.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        copyButton.setEnabled(false);
        copyButton.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(detailArea.getText()), null);
            UiUtil.info(this, "已复制单据明细到剪贴板");
        });
        JButton close = new JButton("关闭");
        close.addActionListener(e -> dispose());
        footer.add(copyButton);
        footer.add(close);
        root.add(footer, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(close);

        UiTheme.styleControls(getContentPane());
        setSize(560, 500);
        setLocationRelativeTo(parent);

        int userId = hospital.ui.Session.getCurrentUser().getUserId();
        AsyncRunner.run(this, statusLabel, "正在查询挂号单 #" + regId + " 最新信息…",
                () -> new RegistrationService().getForUser(regId, userId),
                this::renderDetails);
    }

    public static void show(Component parent, int regId) {
        new RegistrationDetailDialog(parent, regId).setVisible(true);
    }

    private void renderDetails(Registration r) {
        StringBuilder sb = new StringBuilder();
        sb.append("【挂号信息】\n");
        sb.append("挂号单号：#").append(r.getRegId()).append('\n');
        sb.append("患者姓名：").append(val(r.getPatientName()))
                .append(r.getPatientGender() == null ? "" : "（" + r.getPatientGender() + "）").append('\n');
        sb.append("联系电话：").append(val(r.getPatientPhone())).append('\n');
        sb.append("就诊科室：").append(val(r.getDeptName())).append('\n');
        sb.append("出诊医生：").append(val(r.getDoctorName())).append("（").append(val(r.getRegType())).append("）\n");
        sb.append("出诊日期：").append(fmt(r.getWorkDate())).append(' ').append(val(r.getPeriod()))
                .append(r.getSlotSeqNo() == null ? "" : " · 第 " + r.getSlotSeqNo() + " 号").append('\n');
        sb.append("排班状态：").append(val(r.getScheduleStatus())).append('\n');
        sb.append("挂号状态：").append(val(r.getStatus())).append('\n');
        sb.append("挂号时间：").append(fmt(r.getRegTime())).append('\n');
        sb.append("挂号办理人：").append(val(r.getOperatorName())).append("\n\n");

        sb.append("【费用与收费】\n");
        sb.append("医生配置原价：").append(auditAmount(r.getBaseRegFee())).append('\n');
        sb.append("本单应收金额：").append(auditAmount(r.getRegFee())).append('\n');
        sb.append("改价原因：").append(r.getFeeAdjustReason() == null ? "未改价" : r.getFeeAdjustReason()).append('\n');
        sb.append("收费状态：").append(r.getChargeStatus() == null ? "未收费" : r.getChargeStatus()).append('\n');
        sb.append("实收金额：").append(r.getChargedAmount() == null ? "—"
                : money(r.getChargedAmount()) + " 元（" + val(r.getChargePayMethod()) + "）").append('\n');
        sb.append("收费时间：").append(fmt(r.getChargePayTime())).append('\n');

        if ("已退号".equals(r.getStatus()) || "已退费".equals(r.getChargeStatus())) {
            sb.append("\n【退号与退费留痕】\n");
            sb.append("退号办理人：").append(r.getRefundOperatorName() == null ? "历史记录未登记" : r.getRefundOperatorName()).append('\n');
            sb.append("退号时间：").append(fmt(r.getRefundTime())).append('\n');
            sb.append("退费时间：").append(fmt(r.getChargeRefundTime())).append('\n');
            sb.append("退号原因：").append(val(r.getRefundReason())).append('\n');
        }

        detailArea.setText(sb.toString());
        detailArea.setCaretPosition(0);
        statusLabel.setText("挂号单 #" + r.getRegId() + " · " + val(r.getStatus()) + " · "
                + (r.getChargeStatus() == null ? "未收费" : r.getChargeStatus()));
        copyButton.setEnabled(true);
    }

    private static String auditAmount(BigDecimal amount) {
        return amount == null ? "历史记录未登记" : money(amount) + " 元";
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String fmt(LocalDate date) {
        return date == null ? "—" : date.format(DATE_FORMAT);
    }

    private static String fmt(LocalDateTime time) {
        return time == null ? "—" : time.format(TIME_FORMAT);
    }

    private static String val(String text) {
        return text == null || text.isBlank() ? "—" : text;
    }
}
