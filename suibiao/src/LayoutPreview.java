import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import javax.swing.*;

/** 离线预览随标面板的排版，不连接 ELAN，不编入正式程序。 */
public class LayoutPreview {
    static final Color paper=new Color(246,248,250),muted=new Color(84,103,121),
        ink=new Color(24,48,68),green=new Color(12,108,94),soft=new Color(228,241,238);
    /** 层、标签、快捷键（空串表示未绑定），顺序与标签库一致。 */
    static final String[][] TIERS={
        {"ppt纯文本","提示类","7"},{"ppt纯文本","强调类",""},{"ppt纯文本","提示类＋强调类",""},{"ppt纯文本","归纳类",""},
        {"动图","动画gif",""},{"动图","真人gif",""},
        {"学生话语","提问",""},
        {"助教声音","回答","4"},{"助教声音","提问",""},{"助教声音","过渡语",""},{"助教声音","游戏导入语",""},
        {"图片","图","8"},{"图片","二维码",""},{"图片","图＋二维码",""},
        {"动画视频","卡通形象",""},{"动画视频","场景","9"},{"动画视频","开场动画",""},{"动画视频","片尾视频",""},
        {"教师声音","讲解","1"},{"教师声音","提问","2"},{"教师声音","有意沉默","3"},{"教师声音","称赞",""},
        {"教师声音","结束语",""},{"教师声音","导入语",""},{"教师声音","画外音",""},{"教师声音","打招呼",""},
        {"教师声音","回答",""},{"教师声音","过渡语",""},{"教师声音","指令",""},{"教师声音","布置作业",""},
        {"音乐","场景音乐",""},{"音乐","游戏背景音乐",""},
        {"手势","指示型","5"},{"手势","象征型",""},
        {"表情","喜悦",""},{"表情","微笑","6"},{"表情","疑惑",""},
        {"批注符号","圆圈",""},{"批注符号","正误判断",""},
        {"头部动作","点头",""},{"头部动作","摇头",""},
        {"真人出镜","实景",""},
        {"音效","转场",""}};

    static JPanel panel(LayoutManager l){JPanel p=new JPanel(l);p.setOpaque(false);return p;}
    static JPanel grid(int c){return panel(new GridLayout(0,c,6,6));}
    static void height(JComponent c,int n){
        c.setMinimumSize(new Dimension(0,n));c.setPreferredSize(new Dimension(260,n));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE,n));
    }
    static void row(JPanel p,JComponent c,int n){height(c,n);c.setAlignmentX(0);p.add(c);}
    static void space(JPanel p,int n){p.add(Box.createVerticalStrut(n));}
    static JScrollPane scroll(Component c){
        JScrollPane pane=new JScrollPane(c,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);pane.getViewport().setBackground(paper);
        pane.getVerticalScrollBar().setPreferredSize(new Dimension(11,0));return pane;
    }
    static Color tierColor(String n){
        int[] c=SuiBiaoLive.TIER_RGB.get(n);
        return c==null?muted:new Color(c[0],c[1],c[2]);
    }
    static SuiBiaoLive.Btn chip(String title){
        SuiBiaoLive.Btn b=new SuiBiaoLive.Btn(title,()->{});
        b.chip=true;b.setBorder(BorderFactory.createEmptyBorder(7,12,7,12));
        b.setFont(SuiBiaoLive.regular.deriveFont(14f));b.setHorizontalAlignment(SwingConstants.LEFT);
        return b;
    }
    static SuiBiaoLive.Btn flat(String title){
        SuiBiaoLive.Btn b=new SuiBiaoLive.Btn(title,()->{});
        b.flat=true;b.setForeground(muted);b.setFont(SuiBiaoLive.regular.deriveFont(12f));
        b.setBorder(BorderFactory.createEmptyBorder(4,9,4,9));
        return b;
    }
    static JLabel small(String text,Color c){
        JLabel l=new JLabel(text);l.setFont(SuiBiaoLive.regular.deriveFont(12f));l.setForeground(c);return l;
    }
    static JPanel headBox(JLabel head,int w){
        JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));p.setOpaque(false);
        p.setPreferredSize(new Dimension(w,38));p.add(head);return p;
    }

    public static void main(String[] args) throws Exception{
        JPanel root=new JPanel(new BorderLayout(0,10));
        root.setBorder(BorderFactory.createEmptyBorder(10,14,10,14));
        root.setBackground(paper);
        SuiBiaoLive.Stack head=new SuiBiaoLive.Stack();root.add(head,BorderLayout.NORTH);
        SuiBiaoLive.Alert alert=new SuiBiaoLive.Alert();
        JLabel warnIcon=new JLabel(new SuiBiaoLive.Warn());
        alert.text.setFont(SuiBiaoLive.regular.deriveFont(Font.BOLD,13f));
        alert.text.setForeground(new Color(150,35,25));
        alert.text.setText("同层已有 「讲解」 · 未覆盖");
        alert.text.setBorder(BorderFactory.createEmptyBorder(0,4,0,0));
        SuiBiaoLive.Btn dismiss=new SuiBiaoLive.Btn("×",()->{});
        dismiss.setFocusable(false);dismiss.setFont(SuiBiaoLive.regular.deriveFont(14f));
        dismiss.setPreferredSize(new Dimension(26,26));
        alert.add(warnIcon,BorderLayout.WEST);alert.add(alert.text,BorderLayout.CENTER);alert.add(dismiss,BorderLayout.EAST);
        row(head,alert,40);
        JPanel jumpBox=panel(new FlowLayout(FlowLayout.LEFT,6,0));
        jumpBox.add(small("跳转",muted));
        JTextField jump=new JTextField();jump.setFont(SuiBiaoLive.regular);jump.setPreferredSize(new Dimension(130,26));
        jumpBox.add(jump);
        SuiBiaoLive.Btn go=chip(" 跳转 ");go.setBackground(green);go.setPreferredSize(new Dimension(54,26));
        jumpBox.add(go);
        SuiBiaoLive.Btn help=flat("用法");
        SuiBiaoLive.Btn setup=chip("设置");setup.setBackground(soft);setup.setForeground(green);
        JPanel barRight=grid(2);barRight.add(help);barRight.add(setup);
        JPanel bar=panel(new BorderLayout(6,0));bar.add(jumpBox,BorderLayout.WEST);bar.add(barRight,BorderLayout.EAST);
        row(head,bar,28);space(head,8);
        JPanel clock=panel(new BorderLayout(10,0));
        JPanel clockLeft=panel(new FlowLayout(FlowLayout.LEFT,8,0));
        JLabel time=new JLabel("00:03.250");time.setFont(new Font("Consolas",Font.BOLD,26));time.setForeground(ink);
        clockLeft.add(time);clockLeft.add(small("/ 08:56.800",muted));
        clock.add(clockLeft,BorderLayout.WEST);
        JPanel clockRight=panel(new FlowLayout(FlowLayout.LEFT,6,0));
        clockRight.add(chip("起点 I"));clockRight.add(chip("终点 O"));
        SuiBiaoLive.Btn play=chip("播放");play.setBackground(green);play.setPreferredSize(new Dimension(74,32));
        clockRight.add(play);
        clock.add(clockRight,BorderLayout.EAST);
        row(head,clock,38);space(head,4);
        JPanel ctx=panel(new BorderLayout(8,0));
        ctx.add(small("选区 00:10.000–00:13.500  3.5 秒",muted),BorderLayout.WEST);
        ctx.add(small("此刻 教师声音·讲解 · 图片·图",muted),BorderLayout.CENTER);
        ctx.add(small("● 未保存",muted),BorderLayout.EAST);
        row(head,ctx,20);

        JPanel center=panel(new BorderLayout(0,8));
        JPanel markHead=panel(new BorderLayout(6,0));
        JLabel markTitle=new JLabel("标注");markTitle.setFont(SuiBiaoLive.regular.deriveFont(Font.BOLD,13f));markTitle.setForeground(ink);
        markHead.add(markTitle,BorderLayout.WEST);
        markHead.add(small("共 193 条",muted),BorderLayout.EAST);
        center.add(markHead,BorderLayout.NORTH);
        JPanel marks=new JPanel();marks.setLayout(new BoxLayout(marks,BoxLayout.Y_AXIS));marks.setOpaque(false);
        int avail=560;
        JPanel band=null,line=null,chipBox=null;
        String current="";
        for(String[] item:TIERS){
            if(!item[0].equals(current)){
                if(line!=null){chipBox.add(line);band.add(chipBox,BorderLayout.CENTER);marks.add(band);}
                current=item[0];
                band=new JPanel(new BorderLayout(12,0));band.setOpaque(false);
                JLabel name=new JLabel(current);
                name.setIcon(new SuiBiaoLive.Dot(tierColor(current)));
                name.setFont(SuiBiaoLive.regular.deriveFont(Font.BOLD,13f));
                name.setForeground(tierColor(current));
                name.setPreferredSize(new Dimension(102,34));
                band.add(name,BorderLayout.WEST);
                chipBox=new JPanel();chipBox.setLayout(new BoxLayout(chipBox,BoxLayout.Y_AXIS));chipBox.setOpaque(false);
                chipBox.setAlignmentX(0f);chipBox.setMaximumSize(new Dimension(Integer.MAX_VALUE,220));
                band.add(chipBox,BorderLayout.CENTER);
                band.setBorder(BorderFactory.createMatteBorder(0,0,1,0,new Color(234,238,242)));
                band.setAlignmentX(0f);band.setMaximumSize(new Dimension(Integer.MAX_VALUE,220));
                line=null;
            }
            SuiBiaoLive.Btn b=chip(item[1]);
            if(!item[2].isEmpty())b.badge=item[2];else b.setForeground(new Color(104,120,134));
            int w=b.getPreferredSize().width+8;
            if(line!=null&&lineWidth(line)+w>avail){chipBox.add(line);line=null;}
            if(line==null){line=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0));line.setOpaque(false);line.setAlignmentX(0f);}
            line.add(b);
        }
        if(line!=null){chipBox.add(line);band.add(chipBox,BorderLayout.CENTER);marks.add(band);}
        center.add(scroll(marks),BorderLayout.CENTER);
        root.add(center,BorderLayout.CENTER);

        SuiBiaoLive.Stack foot=new SuiBiaoLive.Stack();root.add(foot,BorderLayout.SOUTH);
        JPanel lower=new JPanel();lower.setLayout(new BoxLayout(lower,BoxLayout.Y_AXIS));lower.setOpaque(false);
        JPanel timingRow=panel(new BorderLayout(10,0));
        JPanel timingHeadBox=panel(new FlowLayout(FlowLayout.LEFT,6,0));timingHeadBox.setOpaque(false);
        timingHeadBox.setPreferredSize(new Dimension(252,38));
        timingHeadBox.add(SuiBiaoLive.sectionLabel("计时中"));
        timingHeadBox.add(chip("结束全部"));timingHeadBox.add(chip("取消全部"));
        JPanel runs=new JPanel();runs.setLayout(new SuiBiaoLive.Wrap());runs.setOpaque(false);
        JPanel item=new JPanel(new BorderLayout(6,0));
        item.setBackground(Color.WHITE);
        item.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(230,235,240)),BorderFactory.createEmptyBorder(3,8,3,4)));
        item.add(new JLabel(new SuiBiaoLive.Dot(tierColor("教师声音"))),BorderLayout.WEST);
        item.add(small("讲解  12.4s",ink),BorderLayout.CENTER);
        SuiBiaoLive.Btn drop=chip("×");drop.setFont(SuiBiaoLive.regular.deriveFont(12f));
        drop.setPreferredSize(new Dimension(20,20));item.add(drop,BorderLayout.EAST);
        runs.add(item);
        timingRow.add(timingHeadBox,BorderLayout.WEST);timingRow.add(runs,BorderLayout.CENTER);
        row(lower,timingRow,38);
        JPanel pickRow=panel(new BorderLayout(10,0));
        JPanel chipsPick=panel(new SuiBiaoLive.Wrap(6,6));chipsPick.setOpaque(false);
        chipsPick.add(chip("标选区"));chipsPick.add(chip("标签库"));
        SuiBiaoLive.Btn rewind=chip("写后回起点");rewind.lit(true);chipsPick.add(rewind);
        chipsPick.add(chip("清除选区"));chipsPick.add(chip("选区起点"));
        pickRow.add(headBox(SuiBiaoLive.sectionLabel("选区录入"),72),BorderLayout.WEST);
        pickRow.add(chipsPick,BorderLayout.CENTER);
        row(lower,pickRow,38);
        JPanel toolRow=panel(new BorderLayout(10,0));
        JPanel chipsTools=panel(new SuiBiaoLive.Wrap(6,6));chipsTools.setOpaque(false);
        for(String s:new String[]{"撤销","重做","保存项目","−1 秒","−40 ms","+40 ms","+1 秒"})
            chipsTools.add(chip(s));
        toolRow.add(headBox(SuiBiaoLive.sectionLabel("工具"),72),BorderLayout.WEST);
        toolRow.add(chipsTools,BorderLayout.CENTER);
        row(lower,toolRow,38);
        row(foot,lower,128);
        JPanel cmdRow=panel(new BorderLayout(6,0));
        cmdRow.add(small("指令",muted),BorderLayout.WEST);
        JTextField input=new JTextField();input.setFont(SuiBiaoLive.regular.deriveFont(14f));
        cmdRow.add(input,BorderLayout.CENTER);
        SuiBiaoLive.Btn ok=chip(" 执行 ");ok.setBackground(green);cmdRow.add(ok,BorderLayout.EAST);
        row(foot,cmdRow,32);
        JTextArea status=new JTextArea(
            "点标签开始计时，再点结束 · 右键标签可配置\n在 ELAN 时间轴拖出选区，点标选区写入，写完自动回到选区起点");
        status.setEditable(false);status.setOpaque(false);status.setFont(SuiBiaoLive.regular.deriveFont(12f));
        status.setForeground(green);
        row(foot,scroll(status),34);

        int w=args.length>0?Integer.parseInt(args[0]):840;
        int h=args.length>1?Integer.parseInt(args[1]):600;
        root.setPreferredSize(new Dimension(w,h));
        JFrame frame=new JFrame();
        frame.setUndecorated(true);
        frame.getContentPane().add(root);
        frame.pack();
        frame.setSize(w,h);
        for(int pass=0;pass<3;pass++){frame.validate();}
        frame.pack();
        frame.setSize(w,h);
        frame.validate();
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();
        g.setColor(paper);g.fillRect(0,0,w,h);
        root.printAll(g);
        g.dispose();
        File out=new File(args.length>2?args[2]:"布局预览.png");
        ImageIO.write(img,"png",out);
        System.out.println("saved "+out.getPath());
        System.exit(0);
    }
    static int lineWidth(JPanel p){int w=0;for(Component c:p.getComponents())w+=c.getPreferredSize().width+8;return w;}
}
