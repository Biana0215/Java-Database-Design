package hospital.ui.common;

import java.awt.*;
import java.awt.geom.Path2D;

/** 登录页和工作台共用的矢量院区插画，按底部中心对齐。 */
public final class CampusArt {
    private CampusArt() {}

    public static void paint(Graphics graphics, int right, int bottom, int width) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(right-width, bottom-width*0.68);
        g.scale(width/500d, width/500d);
        g.clipRect(0,0,500,340);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xFFDBA1)); g.fillOval(334,36,86,86);
        g.setColor(new Color(255,255,255,55));
        for(int r : new int[]{114,148,194}) g.drawOval(377-r/2,79-r/2,r,r);
        g.setStroke(new BasicStroke(2,1,1));
        for(int[] bird : new int[][]{{92,86},{118,67},{140,82},{288,34}}) {
            int x=bird[0], y=bird[1];
            g.setColor(new Color(0xB2E6DC));g.drawArc(x,y,10,10,30,60);g.drawArc(x+8,y,10,10,90,60);
        }
        g.setColor(new Color(0x438A90));
        for(int i=0;i<22;i++)g.fillRoundRect(i*24,125+(i*41)%85,27,200,4,4);
        g.setColor(new Color(0x2D7279));g.fillOval(-80,170,340,210);g.fillOval(250,147,400,220);
        // 主楼、两侧病房与连廊
        block(g,67,157,155,140,6,5);block(g,314,142,122,150,5,6);
        g.setColor(new Color(0x68B5B5));g.fillRect(205,68,77,35);
        block(g,161,80,155,209,6,6);
        g.setColor(new Color(0xEAF7E9));g.fillRoundRect(181,76,116,52,6,6);
        g.setColor(new Color(0x008A80));g.fillRoundRect(232,85,13,34,3,3);g.fillRoundRect(222,96,33,12,3,3);
        block(g,121,240,246,56,9,1);
        g.setColor(new Color(0x18616A));g.fillRect(194,239,95,57);
        g.setColor(new Color(0xFFF0CC));g.fillRect(212,259,27,37);g.fillRect(242,259,27,37);
        g.setColor(new Color(0x72E0C5));g.fillRoundRect(177,236,128,13,4,4);
        for(int[] tree : new int[][]{{39,256,44},{95,270,28},{385,264,30},{435,244,43},{477,272,34},{134,278,18}}){
            int x=tree[0],y=tree[1],r=tree[2];
            g.setColor(new Color(0x16897F));g.fillOval(x-r,y-2*r,r*2,r*2+14);
            g.setColor(new Color(0x46C3A4));g.fillOval(x-r,y-2*r,r*3/2,2*r);
            g.setColor(new Color(0x14535C));g.drawLine(x,y-r,x,302);g.drawLine(x,y,x-r/2,y-r/2);
        }
        g.setColor(new Color(0x103D4B));g.fillRect(0,296,500,44);
        g.setColor(new Color(0x75BABB));g.fillPolygon(new int[]{205,279,343,144},new int[]{296,296,340,340},4);
        for(int i=0;i<2;i++) {
            Path2D shrubs=new Path2D.Double(); shrubs.moveTo(-5,340);shrubs.lineTo(-5,235);
            shrubs.curveTo(35,224,50,250,55,275);shrubs.curveTo(91,254,107,285,108,294);
            shrubs.curveTo(140,270,175,300,178,320);shrubs.lineTo(198,345);shrubs.closePath();
            g.setColor(new Color(0x115F60));g.fill(shrubs);
            g.setColor(new Color(0x0B454E));g.fillOval(-53,275,143,115);g.fillOval(50,307,134,69);
            g.translate(500,0);g.scale(-1,1);
        }
        g.dispose();
    }

    private static void block(Graphics2D g,int x,int y,int w,int h,int cols,int rows) {
        g.setColor(new Color(0x62AAAE));g.fillRoundRect(x+18,y,w,h,7,7);
        g.setColor(new Color(0xC9EBE5));g.fillRoundRect(x,y,w,h,7,7);
        int dx=(w-12)/cols;
        for(int i=0;i<cols;i++)for(int j=0;j<rows;j++){
            g.setColor(new Color((i+3*j)%7==2 ? 0xFFE4A6 : 0x418993));
            g.fillRoundRect(x+9+dx*i,y+(h>190?58:13)+j*21,dx-5,13,2,2);
        }
    }
}
