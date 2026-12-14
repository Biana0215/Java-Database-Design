package hospital.ui.module;

import hospital.entity.stat.DailyPaymentStat;
import hospital.entity.stat.DeptCountStat;
import hospital.entity.stat.RateStat;
import hospital.service.StatsService;
import hospital.ui.common.CampusArt;
import hospital.ui.common.Glyph;
import hospital.ui.common.UiTheme;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import static hospital.ui.common.UiTheme.*;

/** 管理员工作台。挂号按挂号时间、号源按出诊日期、日结按收退发生日。 */
public final class OverviewPanel extends JPanel {
    private final StatsService stats = new StatsService();
    private final JLabel[] values = new JLabel[4];
    private final JButton reload = new JButton("刷新",new Glyph("刷新",16));
    private final JLabel time = new JLabel();
    private final Chart volume = new Chart(false);
    private final Chart usage = new Chart(true);
    private record Report(List<DeptCountStat> counts, int used, int total, int refunds, BigDecimal net) {}

    public OverviewPanel(Consumer<String> navigate) {
        super(new BorderLayout(0,16));
        setOpaque(false);
        JPanel summary = new JPanel(new BorderLayout(0,16));
        summary.setOpaque(false);
        JPanel banner = new JPanel(new GridLayout(2,1,0,5)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0,0,NAV,getWidth(),0,new Color(0x207D7C)));
                g.fillRoundRect(0,0,getWidth(),getHeight(),30,30);
                g.clip(new java.awt.geom.RoundRectangle2D.Double(0,0,getWidth(),getHeight(),30,30));
                CampusArt.paint(g,getWidth(),getHeight()+15,Math.min(200,(getHeight()+15)*3/2));
                g.dispose();
            }
        };
        banner.setBorder(BorderFactory.createEmptyBorder(13,26,13,0));
        banner.setPreferredSize(new Dimension(0,124));
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                int height = getHeight() < 555 ? 86 : 124;
                if (height != banner.getPreferredSize().height) {
                    banner.setPreferredSize(new Dimension(0,height));
                    banner.revalidate();
                }
            }
        });
        JLabel welcome = new JLabel("医院挂号系统");
        welcome.setForeground(Color.WHITE);
        welcome.setFont(titleFont(24,true));
        banner.add(welcome);
        JPanel line = new JPanel(new FlowLayout(FlowLayout.LEFT,0,1));
        line.setOpaque(false);
        time.setForeground(new Color(0xD1F0E9));
        time.setFont(font(Font.PLAIN,13));
        line.add(time);
        reload.setForeground(MINT);
        reload.setContentAreaFilled(false);
        reload.setBorder(BorderFactory.createEmptyBorder(0,16,0,4));
        reload.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        reload.addActionListener(e -> refresh());
        line.add(reload);
        banner.add(line);
        summary.add(banner,BorderLayout.NORTH);
        JPanel metrics = new JPanel(new GridLayout(1,4,14,0));
        metrics.setOpaque(false);
        String[] labels={"今日挂号 · 人次","今日出诊号源 · 个","今日退款 · 笔","今日净收入 · 元"};
        String[] icons={"挂号","排班管理","退号","收入统计"};
        Color[] colors={PRIMARY, BLUE, WARNING, VIOLET};
        for (int i=0;i<4;i++) {
            JPanel tile=UiTheme.card(16);
            JLabel label=new JLabel(labels[i],new Glyph(icons[i],19),SwingConstants.LEFT);
            label.setIconTextGap(8);
            label.setForeground(colors[i]);
            label.setFont(titleFont(13,true));
            tile.add(label,BorderLayout.NORTH);
            values[i]=new JLabel("—");
            values[i].setFont(new Font("Segoe UI",Font.BOLD,28));
            tile.add(values[i]);
            metrics.add(tile);
        }
        summary.add(metrics);
        add(summary,BorderLayout.NORTH);
        JPanel charts = new JPanel(new GridLayout(1,2,16,0));
        charts.setOpaque(false);
        charts.add(chartCard("今日科室挂号量", "前 5 名 · 含退号",volume));
        charts.add(chartCard("今日号源使用率", "按出诊日期",usage));
        add(charts);
        JPanel footer=UiTheme.card(16);
        JLabel quick = new JLabel("快捷操作");
        quick.setFont(titleFont(15,true));
        quick.setBorder(BorderFactory.createEmptyBorder(0,4,0,16));
        footer.add(quick,BorderLayout.WEST);
        JPanel actions = new JPanel(new GridLayout(1,4,10,0));
        String[] names={"患者管理","挂号","收费","排班查询"};
        String[] display={"患者管理","办理挂号","收费登记","排班查询"};
        for(int i=0;i<names.length;i++) {
            String name=names[i];
            JButton button = new JButton(display[i],new Glyph(name,18));
            button.setForeground(PRIMARY_DARK);
            button.setBackground(PRIMARY_SOFT);
            button.setIconTextGap(9);
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.putClientProperty("FlatLaf.style","borderWidth: 0; margin: 10,4,10,4");
            button.addActionListener(e -> navigate.accept(name));
            actions.add(button);
        }
        footer.add(actions);
        add(footer,BorderLayout.SOUTH);
    }

    private JPanel chartCard(String title,String note,Chart chart) {
        JPanel card=UiTheme.card(20);
        JPanel heading=new JPanel(new BorderLayout());
        JLabel label=new JLabel(title);
        label.setFont(titleFont(16,true));
        heading.add(label,BorderLayout.WEST);
        JLabel caption=new JLabel(note);
        caption.setFont(font(Font.PLAIN,12));
        caption.setForeground(TEXT_MUTED);
        heading.add(caption,BorderLayout.EAST);
        card.add(heading,BorderLayout.NORTH);
        card.add(chart);
        return card;
    }

    public void refresh() {
        if (!reload.isEnabled()) return;
        reload.setEnabled(false);
        time.setText("正在读取今日数据…");
        new SwingWorker<Report,Void>() {
            @Override protected Report doInBackground() {
                LocalDate today=LocalDate.now();
                var counts=stats.countRegByDept(today,today);
                var rates=stats.slotUsageByDept(today,today);
                var daily=stats.dailySummary(today);
                return new Report(counts,rates.stream().mapToInt(RateStat::getHit).sum(),
                        rates.stream().mapToInt(RateStat::getTotal).sum(),
                        daily.stream().mapToInt(DailyPaymentStat::refundCount).sum(),
                        daily.stream().map(DailyPaymentStat::netAmount).reduce(BigDecimal.ZERO,BigDecimal::add));
            }
            @Override protected void done() {
                reload.setEnabled(true);
                try {
                    Report data=get();
                    values[0].setText(String.valueOf(data.counts.stream().mapToInt(DeptCountStat::getRegCount).sum()));
                    values[1].setText(String.valueOf(data.total));
                    values[2].setText(String.valueOf(data.refunds));
                    values[3].setText(String.format("%,.2f",data.net));
                    volume.data=usage.data=data;
                    repaint();
                    time.setText("今日门诊动态    /    更新于 "+LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    time.setText("更新失败，请检查数据库连接后重试");
                }
            }
        }.execute();
    }

    private static final class Chart extends JComponent {
        private final boolean donut;
        private Report data;
        Chart(boolean donut) {this.donut=donut;}

        @Override protected void paintComponent(Graphics graphics) {
            if (data==null) return;
            Graphics2D g=(Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(UiTheme.font(Font.PLAIN,13));
            int w=getWidth(),h=getHeight();
            int max=data.counts.stream().mapToInt(DeptCountStat::getRegCount).max().orElse(0);
            if ((donut?data.total:max)==0) {
                g.setColor(TEXT_MUTED);
                g.drawString(donut?"今日暂无排班":"今日暂无挂号",w/2-40,h/2);
            } else if (donut) {
                int size=Math.max(36,Math.min(184,Math.min(h-36,w/2-12)));
                int x=(w/2-size)/2, y=(h-size)/2+4;
                double rate=100d*data.used/data.total;
                g.setStroke(new BasicStroke(size*.106f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.setColor(PRIMARY_SOFT);g.drawOval(x,y,size,size);
                g.setColor(PRIMARY);
                if (data.used>0) g.draw(new java.awt.geom.Arc2D.Double(x,y,size,size,90,-rate*3.6,0));
                String text=String.format("%.1f%%",rate);
                g.setFont(new Font("Segoe UI",Font.BOLD,Math.min(28,Math.max(12,size/6))));
                g.setColor(TEXT_PRIMARY);g.drawString(text,x+(size-g.getFontMetrics().stringWidth(text))/2,y+size/2+6);
                g.setFont(UiTheme.font(Font.PLAIN,13));
                int left=w/2+10;
                for(int i=0;i<2;i++) {
                    int line=h/2-13+i*38;
                    g.setColor(i==0?PRIMARY:new Color(0xB8E4DB));g.fillOval(left,line-9,9,9);
                    g.setColor(TEXT_MUTED);g.drawString(i==0?"已挂":"未挂（含停用）",left+16,line);
                    String count=String.valueOf(i==0?data.used:data.total-data.used);
                    g.setColor(TEXT_PRIMARY);g.drawString(count,w-8-g.getFontMetrics().stringWidth(count),line);
                }
            } else {
                int step=Math.max(15,Math.min(54,h/5));
                int lines=Math.min(5,Math.max(1,h/step));
                int y=(h-step*lines)/2+step/2+2;
                for(DeptCountStat stat:data.counts.stream().limit(lines).toList()) {
                    g.setColor(TEXT_PRIMARY);g.drawString(stat.getDeptName(),0,y+5);
                    int width=w-132;
                    g.setColor(TABLE_HEADER_BG);g.fillRoundRect(84,y-5,width,10,10,10);
                    g.setPaint(new GradientPaint(84,0,PRIMARY,84+width,0,new Color(0x56CBB5)));
                    g.fillRoundRect(84,y-5,width*stat.getRegCount()/max,10,10,10);
                    String count=String.valueOf(stat.getRegCount());
                    g.setColor(TEXT_PRIMARY);g.drawString(count,w-6-g.getFontMetrics().stringWidth(count),y+5);
                    y+=step;
                }
            }
            g.dispose();
        }
    }
}
