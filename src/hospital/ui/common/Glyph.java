package hospital.ui.common;

import javax.swing.Icon;
import java.awt.*;
import java.awt.geom.Path2D;

/** 24 单位的线性图标，跟随组件前景色及屏幕缩放。 */
public record Glyph(String key, int size) implements Icon {
    @Override public int getIconWidth() { return size; }
    @Override public int getIconHeight() { return size; }

    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x, y);
        g.scale(size / 24d, size / 24d);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(c.getForeground());
        g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (key) {
            case "标志" -> {
                g.fillRoundRect(0,0,24,24,8,8);
                g.setColor(UiTheme.NAV);
                g.fillRoundRect(9,4,6,16,2,2); g.fillRoundRect(4,9,16,6,2,2);
                g.setColor(c.getForeground()); g.setStroke(new BasicStroke(1.2f));
                path(g,3,12,9,12,11,9,13,15,15,12,21,12);
            }
            case "门诊概览" -> {
                for(int i : new int[]{3,14}) for(int j : new int[]{3,14}) g.drawRoundRect(i,j,7,7,3,3);
            }
            case "患者管理", "用户名" -> {
                g.drawOval(8,3,8,8); g.drawArc(4,14,16,13,0,180);
            }
            case "科室管理" -> {
                g.drawRoundRect(5,3,14,18,2,2); path(g,2,21,22,21); path(g,9,21,9,16,15,16,15,21);
                path(g,12,6,12,12); path(g,9,9,15,9);
            }
            case "医生管理" -> {
                path(g,4,3,2,3,2,8); path(g,10,3,12,3,12,8); g.drawArc(2,3,10,10,180,180);
                path(g,7,13,7,15); g.drawArc(7,9,12,12,180,180); path(g,19,15,19,11); g.drawOval(16,5,6,6);
            }
            case "用户管理" -> {
                g.drawOval(5,4,7,7); g.drawArc(2,14,13,12,0,180);g.drawArc(11,4,7,7,270,180);g.drawArc(11,14,11,12,0,90);
            }
            case "排班管理", "排班查询", "日期" -> {
                g.drawRoundRect(3,5,18,16,4,4);path(g,7,3,7,7);path(g,17,3,17,7);path(g,3,10,21,10);
                if(key.equals("排班查询")){g.drawOval(9,12,5,5);path(g,14,17,16,19);}
                else {path(g,8,15,10,17,15,13);}
            }
            case "挂号", "今日挂号", "就诊确认" -> {
                g.drawRoundRect(4,4,16,18,4,4);g.setColor(c.getBackground());g.fillRect(8,2,8,4);
                g.setColor(c.getForeground());g.drawRoundRect(8,2,8,4,2,2);
                if(key.equals("就诊确认")) path(g,8,13,11,16,16,10);
                else if(key.equals("挂号")){path(g,8,14,16,14);path(g,12,10,12,18);}
                else {path(g,8,11,16,11);path(g,8,16,14,16);}
            }
            case "退号", "退号率" -> {
                path(g,3,4,3,10,9,10);g.drawArc(3,4,17,16,210,310);
                if(key.equals("退号率"))path(g,10,15,15,10);
            }
            case "收费" -> {g.drawRoundRect(2,5,20,14,4,4);path(g,2,10,22,10);path(g,6,15,10,15);}
            case "日结汇总", "收入统计" -> {
                g.drawOval(3,3,18,18);path(g,8,8,12,12,16,8);path(g,12,12,12,17);path(g,9,12,15,12);path(g,9,15,15,15);
            }
            case "挂号量统计" -> {path(g,3,3,3,21,22,21);path(g,8,16,8,12);path(g,13,16,13,6);path(g,18,16,18,9);}
            case "号源使用率" -> {g.drawArc(3,4,17,17,90,270);path(g,11.5,4,11.5,12.5,20,12.5);g.drawArc(6,2,16,16,0,90);path(g,14,2,14,10,22,10);}
            case "修改密码" -> {g.drawRoundRect(4,10,16,11,4,4);g.drawArc(7,2,10,11,0,180);path(g,7,8,7,10);path(g,17,8,17,10);path(g,12,14,12,17);}
            case "数据库配置" -> {g.drawOval(4,3,16,6);g.drawArc(4,9,16,6,180,180);g.drawArc(4,15,16,6,180,180);path(g,4,6,4,18);path(g,20,6,20,18);}
            case "退出登录" -> {path(g,11,3,4,3,4,21,11,21);path(g,10,12,22,12);path(g,17,7,22,12,17,17);}
            case "查询" -> {g.drawOval(3,3,13,13);path(g,15,15,21,21);}
            case "新增" -> {path(g,12,4,12,20);path(g,4,12,20,12);}
            case "刷新" -> {g.drawArc(4,4,16,16,35,300);path(g,20,3,20,9,14,9);}
            case "修改" -> path(g,3,21,4,16,17,3,21,7,8,20,3,21);
            case "箭头" -> path(g,9,6,15,12,9,18);
            default -> {path(g,3,12,21,12);path(g,15,6,21,12,15,18);}
        }
        g.dispose();
    }

    private static void path(Graphics2D g, double... p) {
        Path2D line = new Path2D.Double();
        line.moveTo(p[0],p[1]);
        for (int i=2;i<p.length;i+=2) line.lineTo(p[i],p[i+1]);
        g.draw(line);
    }
}
