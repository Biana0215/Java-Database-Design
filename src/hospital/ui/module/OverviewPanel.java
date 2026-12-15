package hospital.ui.module;

import hospital.entity.PageResult;
import hospital.entity.Registration;
import hospital.entity.SysUser;
import hospital.entity.stat.DeptCountStat;
import hospital.service.RegistrationService;
import hospital.service.StatsService;
import hospital.ui.Session;
import hospital.ui.common.ArtAssets;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.Glyph;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import static hospital.ui.common.UiTheme.*;

/**
 * 现代非对称 Bento Grid 门诊总览大屏：
 * - 上半区：左侧 3D 毛玻璃钴蓝主 Hero 卡（实时总量 + 饱和度进度条 + 快捷直达按钮）+ 右侧 2×2 柔色图标 KPI 矩阵；
 * - 中间区：6:4 非对称双图卡（钴蓝渐变排名条形图 + 渐变环形饱和度仪表）；
 * - 下半区：带圆形患者头像与状态圆点胶囊的「今日最近挂号」。
 */
public final class OverviewPanel extends JPanel {
    private static final String[] RECENT_COLUMNS = {"单号", "患者", "科室", "医生", "就诊时段", "挂号费（元）", "挂号状态", "收费状态"};
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final StatsService stats = new StatsService();
    private final RegistrationService registrations = new RegistrationService();

    private final JLabel heroNumber = new JLabel("—");
    private final JLabel heroSub = new JLabel("正在同步今日实时运行数据…");
    private final JLabel[] kpiValues = new JLabel[4];
    private final JLabel[] kpiSubs = new JLabel[4];
    private final JLabel updated = new JLabel(" ");
    private final JButton reload = linkButton("刷新");
    private final JButton heroPendingBtn = heroGlassButton("停诊待退");
    private final BarChart bars = new BarChart();
    private final Donut donut = new Donut();
    private final JTable recentTable = TableUtil.createReadOnlyTable(RECENT_COLUMNS);

    private double heroUsageRatio = 0.0;

    private record Data(StatsService.OverviewSnapshot snapshot, PageResult<Registration> recent) {}

    public OverviewPanel(Consumer<String> navigate) {
        super(new BorderLayout(0, 14));
        setOpaque(false);

        // 1. 顶部非对称 Bento 区（左 46% 主视觉 Hero 卡 + 右 54% 2x2 KPI 矩阵）
        JPanel topBento = new JPanel(new GridBagLayout());
        topBento.setOpaque(false);
        GridBagConstraints tc = new GridBagConstraints();
        tc.fill = GridBagConstraints.BOTH;
        tc.gridy = 0;
        tc.weighty = 1.0;

        tc.gridx = 0;
        tc.weightx = 0.46;
        tc.insets = new Insets(0, 0, 0, 10);
        topBento.add(buildHeroCard(navigate), tc);

        tc.gridx = 1;
        tc.weightx = 0.54;
        tc.insets = new Insets(0, 6, 0, 0);
        topBento.add(buildKpiMatrix(navigate), tc);
        topBento.setPreferredSize(new Dimension(0, 214));
        add(topBento, BorderLayout.NORTH);

        // 2. 中下区：非对称双图卡 + 今日最近挂号
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.gridy = 0;
        c.weighty = 0.46;
        c.gridx = 0;
        c.weightx = 0.60;
        c.insets = new Insets(0, 0, 14, 7);
        body.add(chartCard("科室挂号热度", "今日 TOP 5", bars), c);

        c.gridx = 1;
        c.weightx = 0.40;
        c.insets = new Insets(0, 7, 14, 0);
        body.add(chartCard("全院号源饱和度", "按出诊日期", donut), c);

        c.gridy = 1;
        c.gridx = 0;
        c.gridwidth = 2;
        c.weighty = 0.54;
        c.insets = new Insets(0, 0, 0, 0);
        body.add(buildRecent(navigate), c);
        add(body, BorderLayout.CENTER);
    }

    private JComponent buildHeroCard(Consumer<String> navigate) {
        final BufferedImage art = ArtAssets.load(ArtAssets.BANNER_ART);
        JPanel hero = new JPanel(new BorderLayout(0, 10)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), h = getHeight();
                Shape clip = new RoundRectangle2D.Double(4, 3, w - 9, h - 8, 22, 22);
                // 柔蓝色环境阴影
                g.setColor(new Color(37, 99, 235, 34));
                g.fill(new RoundRectangle2D.Double(4, 7, w - 9, h - 8, 22, 22));
                g.setClip(clip);
                g.setPaint(new GradientPaint(0, 0, new Color(0x1E40AF), w, h, new Color(0x2563EB)));
                g.fillRect(0, 0, w, h);
                if (art != null) {
                    ArtAssets.paintCover(g, art, 0, 0, w, h, 0.92, 0.5);
                    g.setPaint(new GradientPaint(0, 0, new Color(23, 55, 148, 195), w * 0.68f, 0, new Color(23, 55, 148, 25)));
                    g.fillRect(0, 0, w, h);
                }
                g.setClip(null);
                g.setColor(new Color(255, 255, 255, 58));
                g.draw(clip);
                g.dispose();
            }
        };
        hero.setOpaque(false);
        hero.setBorder(BorderFactory.createEmptyBorder(20, 26, 20, 24));

        JLabel greet = new JLabel(greeting() + "  ·  实时运行概览");
        greet.setFont(titleFont(12, true));
        greet.setForeground(new Color(0xBFDBFE));
        hero.add(greet, BorderLayout.NORTH);

        JPanel mid = new JPanel();
        mid.setOpaque(false);
        mid.setLayout(new BoxLayout(mid, BoxLayout.Y_AXIS));
        JPanel numRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        numRow.setOpaque(false);
        numRow.setAlignmentX(0);
        heroNumber.setFont(numberFont(38));
        heroNumber.setForeground(Color.WHITE);
        JLabel unit = new JLabel("  人次今日挂号");
        unit.setFont(font(Font.PLAIN, 13));
        unit.setForeground(new Color(0xDBEAFE));
        unit.setBorder(BorderFactory.createEmptyBorder(14, 4, 0, 0));
        numRow.add(heroNumber);
        numRow.add(unit);
        mid.add(numRow);

        heroSub.setFont(font(Font.PLAIN, 12));
        heroSub.setForeground(new Color(0xDBEAFE));
        heroSub.setAlignmentX(0);
        heroSub.setBorder(BorderFactory.createEmptyBorder(4, 0, 8, 0));
        mid.add(heroSub);

        JComponent bar = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(240, 6); }
            @Override public Dimension getMaximumSize() { return new Dimension(280, 6); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(255, 255, 255, 48));
                g.fillRoundRect(0, 0, getWidth(), 6, 6, 6);
                int fill = (int) Math.round(getWidth() * Math.max(0, Math.min(1, heroUsageRatio)));
                if (fill > 0) {
                    g.setPaint(new GradientPaint(0, 0, new Color(0x38BDF8), fill, 0, new Color(0x6EE7B7)));
                    g.fillRoundRect(0, 0, Math.max(8, fill), 6, 6, 6);
                }
                g.dispose();
            }
        };
        bar.setAlignmentX(0);
        mid.add(bar);
        hero.add(mid, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        JButton quickReg = new JButton("＋ 办理挂号");
        quickReg.setFont(titleFont(12, true));
        quickReg.setForeground(PRIMARY_DARK);
        quickReg.setBackground(Color.WHITE);
        quickReg.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        quickReg.putClientProperty("FlatLaf.style", "arc: 10; borderWidth: 0; hoverBackground: #EFF6FF; margin: 6,14,6,14");
        quickReg.addActionListener(e -> navigate.accept("挂号"));
        actions.add(quickReg);

        heroPendingBtn.addActionListener(e -> navigate.accept("停诊待处理"));
        actions.add(heroPendingBtn);
        hero.add(actions, BorderLayout.SOUTH);
        return hero;
    }

    private static JButton heroGlassButton(String text) {
        JButton b = new JButton(text);
        b.setFont(titleFont(12, true));
        b.setForeground(Color.WHITE);
        b.setContentAreaFilled(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(255, 255, 255, 130), 1, true),
                BorderFactory.createEmptyBorder(5, 13, 5, 13)));
        return b;
    }

    private JComponent buildKpiMatrix(Consumer<String> navigate) {
        JPanel grid = new JPanel(new GridLayout(2, 2, 12, 10));
        grid.setOpaque(false);
        String[] titles = {"今日出诊号源", "今日净收入", "今日退号笔数", "停诊待退提醒"};
        String[] icons = {"排班管理", "收入统计", "退号", "收费"};
        Color[] accents = {SKY, SUCCESS, WARNING, DANGER};
        for (int i = 0; i < 4; i++) {
            final Color accent = accents[i];
            JPanel card = UiTheme.card(14, 16);
            card.setLayout(new BorderLayout(10, 0));

            JPanel textCol = new JPanel(new GridLayout(3, 1, 0, 1));
            textCol.setOpaque(false);
            JLabel lbl = new JLabel(titles[i]);
            lbl.setFont(font(Font.PLAIN, 12));
            lbl.setForeground(TEXT_MUTED);
            kpiValues[i] = new JLabel("—");
            kpiValues[i].setFont(numberFont(22));
            kpiValues[i].setForeground(TEXT_PRIMARY);
            kpiSubs[i] = new JLabel(" ");
            kpiSubs[i].setFont(font(Font.PLAIN, 11));
            kpiSubs[i].setForeground(TEXT_TERTIARY);
            textCol.add(lbl);
            textCol.add(kpiValues[i]);
            textCol.add(kpiSubs[i]);
            card.add(textCol, BorderLayout.CENTER);

            JLabel iconCircle = new JLabel(new Glyph(icons[i], 19), SwingConstants.CENTER) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(UiTheme.blend(accent, Color.WHITE, 0.13));
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                    g.dispose();
                    super.paintComponent(graphics);
                }
            };
            iconCircle.setForeground(accent);
            iconCircle.setPreferredSize(new Dimension(40, 40));
            JPanel iconWrap = new JPanel(new GridBagLayout());
            iconWrap.setOpaque(false);
            iconWrap.add(iconCircle);
            card.add(iconWrap, BorderLayout.EAST);

            if (i == 3) {
                card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                card.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mouseClicked(java.awt.event.MouseEvent e) { navigate.accept("停诊待处理"); }
                });
            }
            grid.add(card);
        }
        return grid;
    }

    private JPanel chartCard(String title, String note, JComponent chart) {
        JPanel card = UiTheme.card(18, 18);
        card.add(cardHeading(title, UiTheme.pill(note, TEXT_MUTED, TABLE_HEADER_BG)), BorderLayout.NORTH);
        card.add(chart, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildRecent(Consumer<String> navigate) {
        JPanel card = UiTheme.card(18, 18);
        card.setLayout(new BorderLayout(0, 8));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);
        updated.setFont(font(Font.PLAIN, 12));
        updated.setForeground(TEXT_TERTIARY);
        right.add(updated);
        reload.addActionListener(e -> refresh());
        right.add(reload);
        JButton all = linkButton("查看全部 →");
        all.addActionListener(e -> navigate.accept("挂号单记录"));
        right.add(all);
        card.add(cardHeading("今日最近挂号", right), BorderLayout.NORTH);

        int[] widths = {72, 118, 86, 84, 118, 86, 94, 94};
        for (int i = 0; i < widths.length; i++) {
            recentTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        TableUtil.setEmptyText(recentTable, "正在读取今日挂号…");
        JScrollPane scroll = new JScrollPane(recentTable);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(SURFACE);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private static JPanel cardHeading(String title, JComponent right) {
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        JLabel label = new JLabel(title);
        label.setFont(titleFont(15, true));
        label.setForeground(TEXT_PRIMARY);
        heading.add(label, BorderLayout.WEST);
        if (right != null) heading.add(right, BorderLayout.EAST);
        return heading;
    }

    private static JButton linkButton(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("JButton.buttonType", "toolBarButton");
        b.setFont(titleFont(12, true));
        b.setForeground(PRIMARY);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMargin(new Insets(2, 8, 2, 8));
        return b;
    }

    private static String greeting() {
        int hour = LocalTime.now().getHour();
        String period = hour < 6 ? "夜间值班" : hour < 12 ? "上午好" : hour < 18 ? "下午好" : "晚上好";
        SysUser u = Session.getCurrentUser();
        return period + (u == null ? "" : "，" + u.getUsername());
    }

    public void refresh() {
        if (!reload.isEnabled()) return;
        reload.setEnabled(false);
        updated.setText("正在同步…");
        new SwingWorker<Data, Void>() {
            @Override
            protected Data doInBackground() {
                LocalDate today = LocalDate.now();
                StatsService.OverviewSnapshot snapshot = stats.loadOverview(today);
                PageResult<Registration> recent = registrations.searchPage(null, null, today, today,
                        null, null, null, false, 1, 8);
                return new Data(snapshot, recent);
            }

            @Override
            protected void done() {
                reload.setEnabled(true);
                try {
                    render(get());
                    updated.setText("更新于 " + LocalTime.now().format(CLOCK));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    updated.setText("更新失败：" + AsyncRunner.resolveMessage(ex.getCause()));
                    TableUtil.setEmptyText(recentTable, "读取失败，请点击刷新重试");
                }
            }
        }.execute();
    }

    private void render(Data data) {
        StatsService.OverviewSnapshot s = data.snapshot();
        int remain = Math.max(0, s.totalSlots() - s.usedSlots());
        heroUsageRatio = s.totalSlots() == 0 ? 0.0 : (double) s.usedSlots() / s.totalSlots();
        heroNumber.setText(String.valueOf(s.totalRegistrations()));
        heroSub.setText(String.format("号源饱和度 %.1f%%  ·  已预约 %d / 放号 %d",
                heroUsageRatio * 100.0, s.usedSlots(), s.totalSlots()));

        kpiValues[0].setText(String.valueOf(s.totalSlots()));
        kpiSubs[0].setText("已约 " + s.usedSlots() + " · 剩余 " + remain);

        BigDecimal net = s.netIncome() == null ? BigDecimal.ZERO : s.netIncome();
        kpiValues[1].setText("¥" + String.format("%,.2f", net));
        kpiValues[1].setForeground(net.signum() < 0 ? DANGER : TEXT_PRIMARY);
        kpiSubs[1].setText("当日实收减退款");

        kpiValues[2].setText(String.valueOf(s.refundCount()));
        double refundRate = s.totalRegistrations() == 0 ? 0 : s.refundCount() * 100.0 / s.totalRegistrations();
        kpiSubs[2].setText(String.format("退号率 %.1f%%", refundRate));

        kpiValues[3].setText(String.valueOf(s.stoppedPendingCount()));
        kpiValues[3].setForeground(s.stoppedPendingCount() > 0 ? DANGER : SUCCESS);
        kpiSubs[3].setText(s.stoppedPendingCount() > 0 ? "点击立即办理退号 →" : "全部停诊单已结清");
        heroPendingBtn.setText(s.stoppedPendingCount() > 0
                ? "停诊待退 (" + s.stoppedPendingCount() + ")" : "停诊待退");

        bars.data = s.deptCounts();
        donut.used = s.usedSlots();
        donut.total = s.totalSlots();

        List<Object[]> rows = new ArrayList<>();
        for (Registration r : data.recent().items()) {
            rows.add(new Object[]{
                    "#" + r.getRegId(),
                    nz(r.getPatientName()),
                    nz(r.getDeptName()),
                    nz(r.getDoctorName()),
                    nz(r.getPeriod()) + (r.getSlotSeqNo() == null ? "" : " · 第 " + r.getSlotSeqNo() + " 号"),
                    r.getRegFee() == null ? null : r.getRegFee().setScale(2, RoundingMode.HALF_UP),
                    nz(r.getStatus()),
                    r.getChargeStatus() == null ? "未收费" : r.getChargeStatus()
            });
        }
        TableUtil.setEmptyText(recentTable, "今日暂无挂号记录");
        TableUtil.fillRows(recentTable, rows);
        revalidate();
        repaint();
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** 钴蓝至天蓝渐变排名条形图。 */
    private static final class BarChart extends JComponent {
        private List<DeptCountStat> data;

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            int max = data == null ? 0 : data.stream().mapToInt(DeptCountStat::getRegCount).max().orElse(0);
            if (max == 0) {
                g.setFont(font(Font.PLAIN, 13));
                g.setColor(TEXT_TERTIARY);
                String msg = data == null ? "正在读取…" : "今日暂无挂号";
                g.drawString(msg, (w - g.getFontMetrics().stringWidth(msg)) / 2, h / 2);
                g.dispose();
                return;
            }
            List<DeptCountStat> top = data.stream().limit(5).toList();
            int barX = 104, valueW = 42, barMax = Math.max(24, w - barX - valueW);
            int step = Math.max(22, Math.min(36, h / Math.max(1, top.size())));
            int y = Math.max(6, (h - step * top.size()) / 2) + step / 2;
            for (int i = 0; i < top.size(); i++) {
                DeptCountStat stat = top.get(i);
                // 排名小圆标
                g.setColor(i == 0 ? PRIMARY_SOFT : new Color(0xF1F5F9));
                g.fillRoundRect(0, y - 9, 22, 18, 6, 6);
                g.setFont(numberFont(11));
                g.setColor(i == 0 ? PRIMARY : TEXT_MUTED);
                String rk = "0" + (i + 1);
                g.drawString(rk, (22 - g.getFontMetrics().stringWidth(rk)) / 2, y + 4);

                g.setFont(font(Font.PLAIN, 13));
                g.setColor(TEXT_PRIMARY);
                g.drawString(stat.getDeptName(), 30, y + 5);

                g.setColor(new Color(0xEFF4FA));
                g.fillRoundRect(barX, y - 4, barMax, 8, 8, 8);
                int len = Math.max(10, barMax * stat.getRegCount() / max);
                if (i == 0) {
                    g.setPaint(new GradientPaint(barX, 0, PRIMARY, barX + len, 0, SKY));
                } else {
                    g.setPaint(new GradientPaint(barX, 0, new Color(0x93C5FD), barX + len, 0, new Color(0xBAE6FD)));
                }
                g.fillRoundRect(barX, y - 4, len, 8, 8, 8);

                String count = String.valueOf(stat.getRegCount());
                g.setFont(numberFont(13));
                g.setColor(TEXT_PRIMARY);
                g.drawString(count, w - g.getFontMetrics().stringWidth(count), y + 5);
                y += step;
            }
            g.dispose();
        }
    }

    /** 钴蓝至青绿渐变环形仪表盘。 */
    private static final class Donut extends JComponent {
        private int used = -1;
        private int total;

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            int w = getWidth(), h = getHeight();
            if (used < 0 || total == 0) {
                g.setFont(font(Font.PLAIN, 13));
                g.setColor(TEXT_TERTIARY);
                String msg = used < 0 ? "正在读取…" : "今日暂无排班";
                g.drawString(msg, (w - g.getFontMetrics().stringWidth(msg)) / 2, h / 2);
                g.dispose();
                return;
            }
            int size = Math.max(76, Math.min(h - 14, Math.min(144, w / 2 - 12)));
            int x = Math.max(8, w / 2 - size - 6);
            int y = (h - size) / 2;
            double rate = 100.0 * used / total;
            g.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0xECF2FA));
            g.drawOval(x, y, size, size);
            if (used > 0) {
                g.setPaint(new GradientPaint(x, y, PRIMARY, x + size, y + size, SKY));
                g.draw(new Arc2D.Double(x, y, size, size, 90, -rate * 3.6, Arc2D.OPEN));
            }
            String pct = String.format("%.1f%%", rate);
            g.setFont(numberFont(Math.max(18, Math.min(25, size / 5))));
            g.setColor(TEXT_PRIMARY);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(pct, x + (size - fm.stringWidth(pct)) / 2, y + size / 2 + fm.getAscent() / 2 - 3);

            int lx = x + size + 28;
            int ly = h / 2 - 22;
            String[][] legend = {{"已预约", String.valueOf(used)}, {"剩余可挂", String.valueOf(total - used)}};
            Color[] dots = {PRIMARY, new Color(0xCBD5E1)};
            for (int i = 0; i < 2; i++) {
                int boxY = ly + i * 38;
                g.setColor(SURFACE_TINT);
                g.fillRoundRect(lx, boxY - 12, Math.max(118, w - lx - 4), 30, 10, 10);
                g.setColor(dots[i]);
                g.fillOval(lx + 10, boxY - 1, 8, 8);
                g.setFont(font(Font.PLAIN, 12));
                g.setColor(TEXT_MUTED);
                g.drawString(legend[i][0], lx + 24, boxY + 7);
                g.setFont(numberFont(13));
                g.setColor(TEXT_PRIMARY);
                String val = legend[i][1];
                g.drawString(val, lx + Math.max(118, w - lx - 4) - 10 - g.getFontMetrics().stringWidth(val), boxY + 7);
            }
            g.dispose();
        }
    }
}
