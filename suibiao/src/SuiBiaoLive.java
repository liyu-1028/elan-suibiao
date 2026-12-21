import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.swing.*;
import javax.swing.event.*;
import javax.swing.text.JTextComponent;
import javax.xml.parsers.*;
import org.w3c.dom.*;

/** Companion for ELAN 7.1. The only project and playback state are ELAN's.
 *  The UI and all model calls run on the same Swing event thread. */
public final class SuiBiaoLive {
    static final String BASE="mpi.eudico.client.annotator.";
    static final Path HOME=Path.of(System.getProperty("suibiao.home",System.getProperty("java.io.tmpdir")));
    static final Map<JFrame,SuiBiaoLive> windows=new IdentityHashMap<>();
    static final Map<String,Method> methods=new HashMap<>();
    static Class<?> api(String name){
        try{return Class.forName(BASE+name);}catch(Exception ex){throw new IllegalStateException(ex);}
    }
    // Bind public entry points by name, without shipping any ELAN binaries.
    static Object call(Object obj,String name,Object...args){
        Class<?> cls=obj instanceof Class<?> c?c:obj.getClass();
        String k=cls.getName()+"."+name;
        for(Object a:args)k+=":"+(a==null?"-":a.getClass().getName());
        Method m=methods.get(k);
        try{
            if(m==null){
                next: for(Method t:cls.getMethods()){
                    if(!t.getName().equals(name)||t.getParameterCount()!=args.length)continue;
                    Class<?>[] types=t.getParameterTypes();
                    for(int i=0;i<args.length;i++){
                        if(args[i]==null?!types[i].isPrimitive():types[i].isInstance(args[i])||
                            (types[i]==long.class&&args[i] instanceof Long))continue;
                        continue next;
                    }
                    m=t;break;
                }
                if(m==null)throw new NoSuchMethodException(k);
                methods.put(k,m);
            }
            return m.invoke(obj instanceof Class<?>?null:obj,args);
        }catch(ReflectiveOperationException e){
            Throwable cause=e.getCause()==null?e:e.getCause();
            throw new IllegalStateException(name+" 调用失败 · "+cause,cause);
        }
    }
    static void check(boolean ok,String message){if(!ok)throw new IllegalArgumentException(message);}
    static String tm(long n){return String.format(Locale.ROOT,"%02d:%02d.%03d",n/60000,(n/1000)%60,n%1000);}
    static long parse(String s){
        s=s.trim().replace('：',':').replace("秒","");
        check(s.matches("(?:\\d+:){0,2}\\d+(?:\\.\\d{1,3})?"),"时间请写 01:05.250 或 65.25");
        double n=0;for(String p:s.split(":"))n=60*n+Double.parseDouble(p);return Math.round(n*1000);
    }
    static String str(Object obj,String name){return Objects.toString(call(obj,name),"");}
    static long num(Object obj,String name){return ((Number)call(obj,name)).longValue();}
    static boolean yes(Object obj,String name){return Boolean.TRUE.equals(call(obj,name));}
    static List<?> list(Object obj,String name){return (List<?>)call(obj,name);}
    static void log(Throwable t){
        try(PrintWriter w=new PrintWriter(Files.newBufferedWriter(HOME.resolve("live-error.log"),StandardOpenOption.CREATE,StandardOpenOption.APPEND))){
            w.println(new Date());t.printStackTrace(w);
        }catch(Exception ignored){}
    }
    public static void main(String[] args){
        try{
            call(api("ELAN"),"main",(Object)args);
            SwingUtilities.invokeLater(()->{
                KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(SuiBiaoLive::dispatch);
                new javax.swing.Timer(350,e->discover()).start();
            });
        }catch(Throwable t){log(t);JOptionPane.showMessageDialog(null,"无法启动 ELAN\n"+t);System.exit(1);}
    }
    static final Set<JFrame> failed=Collections.newSetFromMap(new WeakHashMap<>());
    static void discover(){
        for(var it=windows.entrySet().iterator();it.hasNext();){
            var x=it.next();var h=x.getValue();
            if(!x.getKey().isDisplayable()||call(x.getKey(),"getViewerManager")!=h.vm){
                h.pulse.stop();h.dialog.dispose();it.remove();
            }
        }
        for(Frame f:Frame.getFrames()){
            if(!(f instanceof JFrame j)||!j.isShowing()||!api("ElanFrame2").isInstance(j)||windows.containsKey(j)||failed.contains(j))continue;
            var vm=call(f,"getViewerManager");
            if(vm==null||call(vm,"getTranscription")==null||call(vm,"getMasterMediaPlayer")==null)continue;
            try{windows.put(j,new SuiBiaoLive(j,vm));}
            catch(Exception ex){log(ex);failed.add(j);JOptionPane.showMessageDialog(j,"随标联动初始化失败："+ex);return;}
        }
    }
    record Tag(String tier,String value){
        public String toString(){return tier+" · "+value;}
        boolean matches(String s){return norm(value).equals(s)||norm(tier+value).equals(s)||
            norm(tier.replace("声音","").replace("话语","")+value).equals(s);}
    }
    record Run(Tag tag,long a){}
    record Span(Tag tag,long a,long b){}
    static String norm(String v){return v.toLowerCase(Locale.ROOT).replaceAll("[\\s·：:/]","").replace('＋','+');}
    final JFrame frame;
    final Object vm,doc;
    final JDialog dialog;
    final javax.swing.Timer pulse;
    final Class<?> factory=api("commands.ELANCommandFactory");
    final Map<String,Run> opened=new LinkedHashMap<>();
    final Set<Tag> tags=new LinkedHashSet<>();
    final Map<Integer,Tag> keys=new TreeMap<>();
    final Properties prefs=new Properties();
    final Path settings=HOME.resolve("live-labels.properties");
    final JLabel time=new JLabel(),state=new JLabel(),info=new JLabel(),range=new JLabel(),here=new JLabel(),countLabel=new JLabel();
    final JTextArea status=area(2);
    final JTextField input=new JTextField(),jump=new JTextField();
    JButton play;
    long pin=-1,finish=-1;
    boolean resumeAfterInput=false;
    long inputTime=-1;
    boolean rewindOn=true,pickerOpen,pickSelection;
    String runsKey="";
    final List<JLabel> runLabels=new ArrayList<>();
    final LinkedHashSet<Tag> recents=new LinkedHashSet<>();
    JPanel root;
    static final Color ink=new Color(24,48,68),green=new Color(12,108,94),soft=new Color(228,241,238);
    static final Font regular=new Font("Microsoft YaHei UI",Font.PLAIN,13);
    static JTextArea area(int lines){
        JTextArea a=new JTextArea(lines,20);a.setWrapStyleWord(false);a.setLineWrap(true);a.setEditable(false);a.setFocusable(false);
        a.setFont(regular);a.setForeground(ink);a.setOpaque(false);return a;
    }
    Object player(){return call(vm,"getMasterMediaPlayer");}
    // The Windows player can reset its counter at EOF while ELAN still shows
    // the last frame (occasionally slightly beyond the media duration).
    static long displayedEnd(Container view,long duration){
        for(Component child:view.getComponents()){
            if(child instanceof JLabel label){
                String value=Objects.toString(label.getText(),"").trim();
                if(value.matches("\\d+:\\d+:\\d+\\.\\d{1,3}")){
                    long stamp=parse(value);
                    if(Math.abs(stamp-duration)<=150)return duration;
                }
            }else if(child instanceof Container sub&&displayedEnd(sub,duration)>0)return duration;
        }
        return 0;
    }
    long now(){
        long cursor=num(player(),"getMediaTime"),end=duration();
        if(cursor<=0&&!playing()&&end>0&&call(vm,"getTimePanel") instanceof Container tp)
            return displayedEnd(tp,end);
        return Math.max(0,Math.min(cursor,end));
    }
    long duration(){return num(player(),"getMediaDuration");}
    boolean playing(){return yes(player(),"isPlaying");}
    Object selection(){return call(vm,"getSelection");}
    Object tier(String name){return call(doc,"getTierWithId",name);}
    void setPlay(boolean b){if(b!=playing())call(player(),b?"start":"stop");}
    void seek(long t){check(t>=0&&t<=duration(),"超出媒体时长");setPlay(false);call(player(),"setMediaTime",t);}
    void nativeAction(String which){
        Action a=(Action)switch(which){
            case "撤销" -> call(factory,"getUndoCA",doc);
            case "重做" -> call(factory,"getRedoCA",doc);
            default -> call(factory,"getCommandAction",doc,"Menu.File.Save");
        };
        check(a!=null&&a.isEnabled(),"ELAN 当前不能"+which);
        a.actionPerformed(new ActionEvent(frame,ActionEvent.ACTION_PERFORMED,which));say("已调用 ELAN "+which);
    }
    void cmd(String id,Object receiver,Object... values){
        Object c=call(factory,"createCommand",doc,id);
        check(c!=null,"此版本缺少 "+id);
        call(c,"execute",receiver,values);
    }
    void createLayer(String name){
        check(!name.isBlank()&&tier(name)==null,"层已存在或层名为空");
        Object chosen=null;
        for(Object type:list(doc,"getLinguisticTypes")){
            if(yes(type,"isTimeAlignable")&&!yes(type,"hasConstraints")&&!yes(type,"isUsingControlledVocabulary")){
                if(chosen==null)chosen=type;
                if(str(type,"getLinguisticTypeName").equals("default-lt")){chosen=type;break;}
            }
        }
        check(chosen!=null,"请先在 ELAN 创建独立可对齐的语言学类型");
        cmd("Menu.Tier.AddNewTier",doc,name,null,str(chosen,"getLinguisticTypeName"),"","",null,null);
        check(tier(name)!=null,"ELAN 未创建该层");say("已新建层 "+name);
    }
    void ensureTier(Tag tag){
        Object tier=tier(tag.tier);
        check(tier!=null,"项目缺少层 “"+tag.tier+"”，请在设置中新建层 "+tag.tier);
        check(!yes(tier,"hasParentTier")&&yes(tier,"isTimeAlignable")&&!yes(call(tier,"getLinguisticType"),"isUsingControlledVocabulary"),
            "仅支持独立时间层，不写入受控词表或引用层");
        check(num(doc,"getTimeChangePropagationMode")==0,"请在 ELAN 切换到正常时间传播模式");
    }
    void validate(Span s){
        ensureTier(s.tag);
        check(s.a>=0&&s.a<s.b&&s.b<=duration(),"请核对区间 "+tm(s.a)+" – "+tm(s.b));
        for(Object ann:(List<?>)call(tier(s.tag.tier),"getOverlappingAnnotations",s.a,s.b)){
            if(num(ann,"getBeginTimeBoundary")<s.b&&num(ann,"getEndTimeBoundary")>s.a)
                throw new IllegalArgumentException("同层已有 “"+str(ann,"getValue")+"” · 未覆盖");
        }
        for(String option:new String[]{"SnapAnnotations","StickAnnotationsWithVideoFrames"})
            check(!Boolean.TRUE.equals(call(api("Preferences"),"getBool",option,null)),"为保证边界准确，请先在 ELAN 关闭自动吸附 / 帧对齐");
    }
    void insert(Span s){insert(s,false);}
    void insert(Span s,boolean fromSelection){
        validate(s);
        Object t=tier(s.tag.tier);
        boolean was=playing();long cursor=now();
        cmd("Menu.Annotation.NewAnnotation",t,s.a,s.b,s.tag.value);
        Object saved=call(t,"getAnnotationAtTime",s.a+(s.b-s.a)/2);
        check(saved!=null&&num(saved,"getBeginTimeBoundary")==s.a&&num(saved,"getEndTimeBoundary")==s.b&&str(saved,"getValue").equals(s.tag.value),
            "ELAN 返回的区间不同，请核对并使用 ELAN 撤销");
        boolean back=fromSelection&&rewindOn;
        if(back){setPlay(false);call(player(),"setMediaTime",Math.max(0,Math.min(s.a,duration())));}
        if(fromSelection){try{call(selection(),"setSelection",s.a,s.b);}catch(Exception ignored){}}
        rememberRecent(s.tag);
        say("已写入 "+s.tag+"\n"+tm(s.a)+" – "+tm(s.b)+(back?"    已回到选区起点，选区保持不变":""));
        if(was&&!playing()&&cursor<duration())setPlay(true);
    }
    void closeRuns(String q,long t,boolean cancel){
        List<Run> chosen=opened.values().stream().filter(r->q.equals("全部")||q.isEmpty()||r.tag.tier.equals(q)||r.tag.matches(norm(q))).toList();
        check(!chosen.isEmpty(),"没有匹配的计时");
        check(q.equals("全部")||chosen.size()==1,"有多层计时，请带上层名");
        if(!cancel)for(Run r:chosen)validate(new Span(r.tag,r.a,t));
        for(Run r:chosen){
            if(!cancel)insert(new Span(r.tag,r.a,t));
            opened.remove(r.tag.tier);
        }
        if(cancel)say("已取消计时");else if(chosen.size()>1)say("已写入 "+chosen.size()+" 条，每条可单独撤销");
    }
    void choose(Tag tag,long t,boolean begin){
        check(tag!=null,"尚未绑定此数字");ensureTier(tag);
        if(pin>=0&&!begin){insert(new Span(tag,pin,finish>=0?finish:t),true);pin=finish=-1;return;}
        Run r=opened.get(tag.tier);
        if(r!=null){
            check(!begin||!r.tag.equals(tag),"这个标签已经计时");
            insert(new Span(r.tag,r.a,t));opened.remove(tag.tier);
            if(r.tag.equals(tag))return;
        }
        check(t>=0&&t<duration(),"已经到片尾");
        check(call(tier(tag.tier),"getAnnotationAtTime",t)==null,"该层当前位置已有标注，请在 ELAN 直接修改");
        opened.put(tag.tier,new Run(tag,t));say("计时中 · "+tag+"   "+tm(t));
    }
    Tag find(String s){
        String name=norm(s);
        var matches=tags.stream().filter(x->x.matches(name)&&tier(x.tier)!=null).toList();
        if(matches.isEmpty())matches=tags.stream().filter(x->x.matches(name)).toList();
        check(!matches.isEmpty(),"未找到标签，请在设置中添加");
        check(matches.size()==1,"同名标签请加层名，例如 教师提问");
        return matches.get(0);
    }
    void readTags()throws Exception{
        Path p=Path.of(System.getProperty("suibiao.root"),"我的标签.xml");
        DocumentBuilderFactory factory=DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        try(InputStream in=Files.exists(p)?Files.newInputStream(p):getClass().getResourceAsStream("/defaults.xml")){
            NodeList tiers=factory.newDocumentBuilder().parse(in).getElementsByTagName("Tier");
            for(int i=0;i<tiers.getLength();i++){
                Element tier=(Element)tiers.item(i);NodeList children=tier.getElementsByTagName("Tag");
                for(int j=0;j<children.getLength();j++){
                    Element el=(Element)children.item(j);Tag tag=new Tag(tier.getAttribute("name"),el.getAttribute("name"));
                    tags.add(tag);if(el.hasAttribute("key"))keys.put(Integer.valueOf(el.getAttribute("key")),tag);
                }
            }
        }
        for(Object t:list(doc,"getTiers"))for(Object ann:list(t,"getAnnotations")){
            String v=str(ann,"getValue").trim();if(!v.isEmpty()&&v.length()<=48)tags.add(new Tag(str(t,"getName"),v));
        }
        loadPrefs();
        applyPrefs();
    }
    static String pair(Tag t){return t.tier+"\t"+t.value;}
    static String symbol(int k){return k<10?Integer.toString(k):Character.toString(k);}
    static int code(String s){return s.matches("[1-9]")?Integer.parseInt(s):s.charAt(0);}
    static final String SHORTCUTS="123456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    void loadPrefs()throws IOException{
        prefs.clear();
        if(Files.exists(settings))try(Reader r=Files.newBufferedReader(settings)){prefs.load(r);}
    }
    void applyPrefs(){
        for(String k:new TreeSet<>(prefs.stringPropertyNames())){
            boolean shortcut=k.length()==1&&SHORTCUTS.contains(k);
            if(!shortcut&&!k.startsWith("tag:"))continue;
            String[] pair=prefs.getProperty(k).split("\t",2);
            if(pair.length==2){
                Tag tag=new Tag(pair[0],pair[1]);tags.add(tag);
                if(shortcut)keys.put(code(k),tag);
            }else if(shortcut)keys.remove(code(k));
        }
        tags.removeIf(t->prefs.containsKey("hide:"+pair(t)));
        keys.values().removeIf(t->!tags.contains(t));
        // A renamed layer keeps its shortcut assignments in this project.
        // Other projects and ELAN undo can still use the original layer.
        for(String name:layers){
            String old=prefs.getProperty("source:"+name);
            if(old==null||tier(old)!=null)continue;
            keys.replaceAll((k,t)->{
                Tag next=new Tag(name,t.value);
                return t.tier.equals(old)&&tags.contains(next)?next:t;
            });
        }
    }
    static void store(Properties data,Path dest)throws IOException{
        Files.createDirectories(HOME);
        Path tmp=Files.createTempFile(HOME,"live",".tmp");
        try{
            try(Writer w=Files.newBufferedWriter(tmp)){data.store(w,"SuiBiao Live");}
            try{Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,dest,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    void remember(Tag tag){
        String v=pair(tag);prefs.remove("hide:"+v);prefs.setProperty("tag:"+v,v);
    }
    void commit(){
        try{
            store(prefs,settings);
            tags.clear();keys.clear();readTags();updateKeys();
        }catch(Exception e){throw new IllegalStateException("保存标签失败 "+e.getMessage(),e);}
    }
    boolean withCtrl(String k){
        return Boolean.parseBoolean(prefs.getProperty("ctrl:"+k,code(k)>9?"true":"false"));
    }
    String combo(String k){return (withCtrl(k)?"Ctrl + Alt + ":"Alt + ")+k;}
    void editTag(Tag old,Tag next,String key,boolean ctrl)throws IOException{
        loadPrefs();
        if(old!=null){
            if(!old.equals(next)){
                check(opened.values().stream().noneMatch(r->r.tag.equals(old)),"请先结束该标签的计时");
                prefs.remove("tag:"+pair(old));prefs.setProperty("hide:"+pair(old),"1");
            }
            keys.forEach((id,t)->{if(t.equals(old))prefs.setProperty(symbol(id),"");});
        }
        if(next!=null){
            remember(next);
            if(key!=null){
                prefs.setProperty(key,pair(next));
                prefs.setProperty("ctrl:"+key,Boolean.toString(ctrl));
            }
        }
        commit();
    }
    void persist(Tag tag,String digit){
        try{editTag(digit==null?null:tag,tag,digit,false);}
        catch(IOException e){throw new IllegalStateException("读取配置失败",e);}
        say((digit==null?"已添加 ":"已绑定 "+digit+"  ")+tag);
    }
    List<String> layerNames(){
        return list(doc,"getTiers").stream().map(t->str(t,"getName")).toList();
    }
    List<String> layers=List.of();
    void renameLayer(String old,String name)throws IOException{
        Object t=tier(old);
        check(t!=null&&tier(name)==null,"请使用未占用的层名");
        check(!opened.containsKey(old),"请先结束该层的计时");
        ensureTier(new Tag(old,""));
        loadPrefs();
        cmd("Menu.Tier.ChangeTier",t,name,call(t,"getParentTier"),str(call(t,"getLinguisticType"),"getLinguisticTypeName"),
            call(t,"getParticipant"),call(t,"getAnnotator"),call(t,"getDefaultLocale"),call(t,"getLangRef"));
        check(tier(name)==t,"ELAN 未完成更名");
        for(Tag tag:tags)if(tag.tier.equals(old))remember(new Tag(name,tag.value));
        prefs.setProperty("source:"+name,prefs.getProperty("source:"+old,old));
        layers=layerNames();commit();say("已更名为 "+name+"，请在 ELAN 保存");
    }
    void execute(String s,long t){
        s=s.trim().replaceAll("\\s+"," ").replaceAll("[。！]+$","");
        switch(s){
            case "播放" -> {setPlay(true);return;}
            case "暂停" -> {setPlay(false);return;}
            case "撤销","重做","保存" -> {nativeAction(s);return;}
            case "起点" -> {pin=t;finish=-1;say("已记起点 "+tm(t));return;}
            case "终点" -> {check(pin>=0&&t>pin,"请先定起点");finish=t;setPlay(false);call(selection(),"setSelection",pin,t);say("选区已同步到 ELAN，按数字写入");return;}
            case "清除区间" -> {pin=finish=-1;call(selection(),"setSelection",0L,0L);say("已清除选区");return;}
            case "全部结束","结束全部","0" -> {closeRuns("全部",t,false);return;}
            case "结束语" -> {choose(find(s),t,false);return;}
        }
        if(s.matches("[1-9]")){choose(keys.get(Integer.valueOf(s)),t,false);return;}
        if(s.startsWith("跳到")){seek(parse(s.substring(2)));return;}
        if(s.startsWith("新增层 ")){createLayer(s.substring(4).trim());return;}
        if(s.startsWith("结束")||s.startsWith("取消计时")){
            boolean cancel=s.startsWith("取消计时");closeRuns(s.substring(cancel?4:2).trim(),t,cancel);return;
        }
        Matcher m=Pattern.compile("^(?:新增类型|新增标签) (\\S+) (.+)$").matcher(s);
        if(m.matches()){
            check(tier(m.group(1))!=null,"先输入 新增层 "+m.group(1));persist(new Tag(m.group(1),m.group(2)),null);return;
        }
        m=Pattern.compile("^绑定 ([1-9]) (.+)$").matcher(s);
        if(m.matches()){persist(find(m.group(2)),m.group(1));return;}
        m=Pattern.compile("^选区 *(.+)$").matcher(s);
        if(m.matches()){
            insert(new Span(find(m.group(1)),num(selection(),"getBeginTime"),num(selection(),"getEndTime")),true);return;
        }
        m=Pattern.compile("^(?:刚才|最近|过去) *(\\d+(?:\\.\\d+)?) *秒 *(?:标注为|标记为|是)? *(.+)$").matcher(s);
        if(m.matches()){insert(new Span(find(m.group(2)),t-parse(m.group(1)),t));return;}
        m=Pattern.compile("^(?:把|从)? *第?([\\d.:：]+)秒? *(?:到|至|-|~) *第?([\\d.:：]+)秒? *(?:标记为|标注为|标为)? *(.+)$").matcher(s);
        if(m.matches()){insert(new Span(find(m.group(3)),parse(m.group(1)),parse(m.group(2))));return;}
        boolean begin=s.startsWith("开始");choose(find(begin?s.substring(2):s),t,begin);
    }
    void say(String text){
        alert.setVisible(false);
        status.setForeground(green);status.setText(text);status.setCaretPosition(0);status.setToolTipText(text);
    }
    void raise(String message){
        String text=message==null||message.isBlank()?"操作未完成":message;
        String shown=text.length()>72?text.substring(0,71)+"…":text;
        alertText.setText(shown);alertText.setToolTipText(text);
        alert.setVisible(true);alertTimer.restart();
        status.setForeground(new Color(161,49,25));status.setText(text);status.setCaretPosition(0);status.setToolTipText(text);
    }
    void showHelp(){
        JTextArea a=new JTextArea();
        a.setText("① 选片段\n"+
            "   在 ELAN 时间轴上拖出一段 → 点随标「标选区」→ 选标签 → 写入。\n"+
            "   写完播放位置自动回到选区起点，选区保留，可以连续标同一段的不同层。\n\n"+
            "② 边看边记\n"+
            "   在 ELAN 里按 Alt + 数字开始计时，再按一次结束；或直接点随标上的标签。\n"+
            "   计时中的条目出现在「计时中」区，显示已记时长，每条可单独取消。\n\n"+
            "③ 收尾\n"+
            "   工具区可以撤销、重做、保存项目；底部指令栏能直接写\n"+
            "   「跳到 01:39.000」「刚才3秒 微笑」「结束讲解」这类命令。\n\n"+
            "小技巧\n"+
            "   · 悬停标签看快捷键，右键标签可改名称或换键。\n"+
            "   · 「并排」把 ELAN 和随标左右排好，「精简」收起工具区。\n"+
            "   · 标签按 ELAN 的层配色着色，和时间轴颜色一致。");
        a.setEditable(false);a.setFocusable(false);a.setBackground(paper);
        a.setFont(regular.deriveFont(13f));a.setForeground(ink);a.setLineWrap(true);a.setWrapStyleWord(true);
        a.setBorder(BorderFactory.createEmptyBorder(12,14,12,14));a.setPreferredSize(new Dimension(430,340));
        JScrollPane pane=new JScrollPane(a);pane.setBorder(null);pane.getViewport().setBackground(paper);
        JOptionPane.showMessageDialog(dialog,pane,"随标 · 三步上手",JOptionPane.PLAIN_MESSAGE);
    }
    void run(Runnable fn){
        try{
            check(frame.isShowing()&&call(frame,"getViewerManager")==vm&&call(vm,"getTranscription")==doc,"ELAN 项目已切换，请重新选择");
            check(frame.isEnabled(),"请先处理 ELAN 对话框");
            fn.run();tick();
        }catch(Exception e){
            raise(e.getMessage());
            if(!(e instanceof IllegalArgumentException))log(e);
        }
    }
    void anchor(){
        if(inputTime<0)inputTime=now();
    }
    void releaseAnchor(){
        inputTime=-1;
    }
    void textMode(){
        resumeAfterInput=playing();anchor();
        if(resumeAfterInput)setPlay(false);
        input.requestFocusInWindow();input.selectAll();
        say("输入指令后回车，Esc 取消。相对时间以进入输入框时的位置为准。");
    }
    void leave(boolean resume){
        input.setText("");inputTime=-1;
        if(resume&&resumeAfterInput&&!playing())setPlay(true);
        resumeAfterInput=false;
    }
    void submit(){
        String s=input.getText().trim();
        if(!s.isEmpty())execute(s,inputTime>=0?inputTime:now());
        leave(!s.matches("跳到.*|暂停|终点|保存|撤销|重做"));
    }
    void tick(){
        long pos=now();String title=str(doc,"getName");
        if(!dialog.getTitle().equals("随标   ·   "+title))dialog.setTitle("随标   ·   "+title);
        time.setText(tm(pos));play.setText(playing()?"暂停":"播放");
        state.setText("/ "+tm(duration()));
        long a=num(selection(),"getBeginTime"),b=num(selection(),"getEndTime");
        range.setText("选区 "+(b>a?tm(a)+"–"+tm(b)+"  "+String.format(Locale.ROOT,"%.1f 秒",(b-a)/1000.0):"无")+(pin<0?"":"  I "+tm(pin)));
        var lines=new ArrayList<String>();int n=0;
        for(Object tier:list(doc,"getTiers")){
            n+=num(tier,"getNumberOfAnnotations");
            Object ann=call(tier,"getAnnotationAtTime",pos);
            if(ann!=null)lines.add(str(tier,"getName")+"  ·  "+str(ann,"getValue").trim());
        }
        info.setText(yes(doc,"isChanged")?"● 未保存":"已保存");
        countLabel.setText("共 "+n+" 条");
        String text=lines.isEmpty()?"":"此刻 "+String.join(" · ",lines);
        if(text.length()>30)text=text.substring(0,29)+"…";
        if(!here.getText().equals(text))here.setText(text);
        refreshRuns(pos);
        timingRow.setVisible(!opened.isEmpty());
        for(var entry:chipByTag.entrySet()){
            Tag tag=entry.getKey();
            Run r=opened.get(tag.tier);
            entry.getValue().lit(r!=null&&r.tag.equals(tag));
        }
        List<String> current=layerNames();
        if(!current.equals(layers)&&dialog.isEnabled()){
            layers=current;
            try{tags.clear();keys.clear();readTags();updateKeys();}catch(Exception e){log(e);}
        }
    }
    static final Color paper=new Color(246,248,250),muted=new Color(84,103,121),line=new Color(217,226,232);
    static JPanel panel(LayoutManager layout){
        JPanel p=new JPanel(layout);p.setOpaque(false);return p;
    }
    static JPanel grid(int cols){return panel(new GridLayout(0,cols,6,6));}
    static JLabel label(String text,boolean bold){
        JLabel l=new JLabel(text);l.setForeground(bold?ink:muted);
        l.setFont(bold?regular.deriveFont(Font.BOLD):regular);return l;
    }
    static JLabel sectionLabel(String text){
        JLabel l=new JLabel(text);l.setFont(regular.deriveFont(Font.BOLD,13f));l.setForeground(ink);
        l.setBorder(BorderFactory.createEmptyBorder(0,2,0,0));return l;
    }
    // 与 ELAN 时间轴一致的层配色，标签按钮按层着色，便于一眼分辨
    static final Map<String,int[]> TIER_RGB=new LinkedHashMap<>();
    static{
        TIER_RGB.put("实物",new int[]{160,160,90});TIER_RGB.put("ppt纯文本",new int[]{0,90,0});
        TIER_RGB.put("动图",new int[]{90,90,0});TIER_RGB.put("学生话语",new int[]{0,90,160});
        TIER_RGB.put("助教声音",new int[]{90,0,160});TIER_RGB.put("图片",new int[]{0,0,90});
        TIER_RGB.put("动画视频",new int[]{90,0,0});TIER_RGB.put("教师声音",new int[]{0,160,0});
        TIER_RGB.put("音乐",new int[]{90,160,0});TIER_RGB.put("手势",new int[]{160,90,0});
        TIER_RGB.put("表情",new int[]{160,0,160});TIER_RGB.put("批注符号",new int[]{160,90,90});
        TIER_RGB.put("头部动作",new int[]{90,160,160});TIER_RGB.put("表格",new int[]{0,160,160});
        TIER_RGB.put("真人出镜",new int[]{160,90,160});TIER_RGB.put("音效",new int[]{0,160,90});
    }
    Color tierColor(String name){int[] c=TIER_RGB.get(name);return c==null?muted:new Color(c[0],c[1],c[2]);}
    /** 换行流式布局：按容器宽度自动折行，用于标签芯片和工具行。 */
    static class Wrap extends FlowLayout{
        Wrap(){super(LEFT,6,6);}
        Wrap(int hgap,int vgap){super(LEFT,hgap,vgap);}
        @Override public Dimension preferredLayoutSize(Container target){return size(target,true);}
        @Override public Dimension minimumLayoutSize(Container target){return size(target,false);}
        private Dimension size(Container target,boolean preferred){
            synchronized(target.getTreeLock()){
                Insets ins=target.getInsets();
                int hgap=getHgap(),vgap=getVgap();
                int avail=target.getWidth()>0?target.getWidth()-(ins.left+ins.right+hgap*2):Integer.MAX_VALUE;
                Dimension dim=new Dimension(0,0);
                int rowWidth=0,rowHeight=0;
                for(int i=0;i<target.getComponentCount();i++){
                    Component m=target.getComponent(i);
                    if(!m.isVisible())continue;
                    Dimension d=preferred?m.getPreferredSize():m.getMinimumSize();
                    if(rowWidth>0&&rowWidth+d.width>avail){
                        dim.width=Math.max(dim.width,rowWidth);dim.height+=rowHeight+vgap;
                        rowWidth=0;rowHeight=0;
                    }
                    if(rowWidth>0)rowWidth+=hgap;
                    rowWidth+=d.width;rowHeight=Math.max(rowHeight,d.height);
                }
                dim.width=Math.max(dim.width,rowWidth);dim.height+=rowHeight;
                dim.width+=ins.left+ins.right+hgap*2;dim.height+=ins.top+ins.bottom+vgap*2;
                return dim;
            }
        }
    }
    static class Warn implements Icon{
        public int getIconWidth(){return 18;}
        public int getIconHeight(){return 18;}
        public void paintIcon(Component comp,Graphics g,int x,int y){
            Graphics2D g2=(Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(176,58,42));g2.fillOval(x,y,18,18);
            g2.setColor(Color.WHITE);g2.setFont(new Font("Segoe UI",Font.BOLD,12));
            g2.drawString("!",x+6,y+14);g2.dispose();
        }
    }
    /** 顶部红色警示条：错误信息比正文更醒目，出现时把窗口整体下推一行。 */
    static class Alert extends JPanel{
        final JLabel text=new JLabel();
        Alert(){super(new BorderLayout(8,0));setOpaque(false);}
        protected void paintComponent(Graphics g0){
            Graphics2D g=(Graphics2D)g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(253,236,234));g.fillRoundRect(0,0,getWidth()-1,getHeight()-1,12,12);
            g.setColor(new Color(236,201,196));g.drawRoundRect(0,0,getWidth()-1,getHeight()-1,12,12);
            g.setColor(new Color(176,58,42));g.fillRoundRect(0,0,4,getHeight()-1,4,4);
            g.dispose();super.paintComponent(g);
        }
    }
    static class Dot implements Icon{
        final Color c;
        Dot(Color c){this.c=c;}
        public int getIconWidth(){return 8;}
        public int getIconHeight(){return 18;}
        public void paintIcon(Component comp,Graphics g,int x,int y){
            Graphics2D g2=(Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(c);g2.fillRoundRect(x,y+2,4,14,4,4);g2.dispose();
        }
    }
    static class Btn extends JButton {
        boolean on,chip,flat;
        String badge,sub,shortTitle;
        Color accent;
        Btn(String title,Runnable action){
            super(title);enableInputMethods(false);setFont(regular);setForeground(ink);setBackground(Color.WHITE);
            setRolloverEnabled(true);setFocusPainted(false);setContentAreaFilled(false);setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(2,4,2,4));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e->action.run());
        }
        void lit(boolean yes){if(on!=yes){on=yes;repaint();}}
        public Dimension getPreferredSize(){
            Dimension d=super.getPreferredSize();
            if(badge!=null)d.width+=30;
            return d;
        }
        static String fit(Graphics2D g,String text,int w){
            FontMetrics fm=g.getFontMetrics();
            if(fm.stringWidth(text)<=w)return text;
            int n=text.length();
            while(n>0&&fm.stringWidth(text.substring(0,n)+"…")>w)n--;
            return text.substring(0,n)+"…";
        }
        protected void paintComponent(Graphics g0){
            Graphics2D g=(Graphics2D)g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w=getWidth(),h=getHeight();
            if(!isEnabled())g.setComposite(AlphaComposite.SrcOver.derive(.45f));
            boolean hover=getModel().isRollover(),pressed=getModel().isPressed(),solid=on||getBackground().equals(green);
            if(flat){
                if(on||hover){g.setColor(soft);g.fillRoundRect(0,0,w,h,10,10);}
                g.setColor(on?green:getForeground());
                String t=fit(g,getText(),w-6);FontMetrics fm=g.getFontMetrics();
                g.drawString(t,(w-fm.stringWidth(t))/2,(h-fm.getHeight())/2+fm.getAscent());
                g.dispose();return;
            }
            Color bg=solid?(hover?green.darker():green):hover?soft:getBackground();
            g.setColor(pressed?bg.darker():bg);g.fillRoundRect(0,0,w,h,12,12);
            g.setColor(hover||isFocusOwner()||solid?green:line);g.drawRoundRect(0,0,w-1,h-1,12,12);
            if(accent!=null&&!solid){g.setColor(accent);g.fillRoundRect(0,0,4,h,4,4);}
            if(badge==null){
                g.setColor(solid?Color.WHITE:getForeground());
                String title=fit(g,getText(),w-8);FontMetrics fm=g.getFontMetrics();
                g.drawString(title,(w-fm.stringWidth(title))/2,(h-fm.getHeight())/2+fm.getAscent());
            }else{
                boolean bare=sub==null||sub.isEmpty();
                boolean two=!bare&&h>=52;
                int bh=20;
                int y=bare?Math.max(3,(h-bh)/2):(two?8:Math.max(3,(h-bh)/2));
                g.setColor(solid?Color.WHITE:soft);g.fillRoundRect(8,y,bh,bh,7,7);
                g.setColor(green);g.setFont(new Font("Consolas",Font.BOLD,13));
                g.drawString(badge,8+(bh-g.getFontMetrics().stringWidth(badge))/2,y+15);
                g.setFont(regular.deriveFont(Font.BOLD,w<110?12f:14f));g.setColor(solid?Color.WHITE:getForeground());
                FontMetrics fm=g.getFontMetrics();
                int tx=8+bh+8;
                int baseline=bare?(h+fm.getAscent()-fm.getDescent())/2:y+15;
                g.drawString(fit(g,bare||two?getText():shortTitle,w-tx-8),tx,baseline);
                if(two){
                    g.setColor(solid?soft:muted);g.setFont(regular.deriveFont(12f));
                    g.drawString(fit(g,sub,w-16),10,h-10);
                }
            }
            g.dispose();
        }
    }
    Btn button(String title,Runnable fn){
        return new Btn(title,()->run(()->{if(inputTime>=0)leave(false);fn.run();}));
    }
    Btn flatButton(String title,Runnable fn,String tip){
        Btn b=button(title,fn);
        b.flat=true;b.setForeground(muted);b.setFont(regular.deriveFont(12f));
        b.setBorder(BorderFactory.createEmptyBorder(4,8,4,8));
        if(tip!=null)b.setToolTipText(tip);
        return b;
    }
    Btn chip(String title,Runnable fn){
        Btn b=button(title,fn);
        b.chip=true;b.setBorder(BorderFactory.createEmptyBorder(7,12,7,12));b.setFont(regular.deriveFont(14f));
        b.setHorizontalAlignment(SwingConstants.LEFT);b.setFocusPainted(false);
        return b;
    }
    static class Stack extends JPanel implements Scrollable{
        Stack(){setLayout(new BoxLayout(this,BoxLayout.Y_AXIS));setOpaque(false);}
        public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        public int getScrollableUnitIncrement(Rectangle r,int axis,int dir){return 22;}
        public int getScrollableBlockIncrement(Rectangle r,int axis,int dir){return Math.max(22,r.height-24);}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return false;}
    }
    static void height(JComponent c,int n){
        c.setMinimumSize(new Dimension(0,n));c.setPreferredSize(new Dimension(260,n));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE,n));
    }
    static void row(JPanel p,JComponent c,int n){
        height(c,n);c.setAlignmentX(0);
        p.add(c);
    }
    static void space(JPanel p,int n){p.add(Box.createVerticalStrut(n));}
    static JScrollPane scroll(Component c){
        JScrollPane pane=new JScrollPane(c,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);pane.getViewport().setBackground(paper);
        pane.getVerticalScrollBar().setPreferredSize(new Dimension(11,0));return pane;
    }
    final Map<Tag,Btn> chipByTag=new LinkedHashMap<>();
    final JPanel marks=new JPanel(),runsPanel=new JPanel();
    final JPanel lower=new JPanel(),markHead=panel(new BorderLayout(6,0));
    final JPanel timingRow=panel(new BorderLayout(10,0)),pickRow=panel(new BorderLayout(10,0)),toolRow=panel(new BorderLayout(10,0));
    final JPanel chipsTime=panel(new Wrap(6,6)),chipsPick=panel(new Wrap(6,6)),chipsTools=panel(new Wrap(6,6));
    JPanel center;
    final JScrollPane marksScroll=scroll(marks);
    final Btn rewind=new Btn("写后回起点",()->run(this::toggleRewind));
    final JPanel picker=panel(new BorderLayout(0,6));
    final JTextField query=new JTextField();
    final JList<Object> pickList=new JList<>(new DefaultListModel<>());
    final JLabel pickTitle=label("",true);
    final JLabel timingHead=sectionLabel("计时中"),pickHead=sectionLabel("选区录入"),toolHead=sectionLabel("工具");
    final Alert alert=new Alert();
    final JLabel alertText=alert.text;
    final javax.swing.Timer alertTimer=new javax.swing.Timer(12000,e->alert.setVisible(false));
    int lastAvail=-1;
    void layoutTiles(){buildBands();}
    Integer keyOf(Tag t){
        for(var e:keys.entrySet())if(e.getValue().equals(t))return e.getKey();
        return null;
    }
    void buildBands(){buildBands(false);}
    void buildBands(boolean force){
        int avail=Math.max(240,marks.getWidth()-126);
        if(!force&&avail==lastAvail)return;
        lastAvail=avail;
        marks.removeAll();chipByTag.clear();
        for(String tierName:layers){
            List<Tag> list=new ArrayList<>();
            for(Tag t:tags)if(t.tier.equals(tierName))list.add(t);
            if(list.isEmpty())continue;
            list.sort((a,b)->{
                Integer ka=keyOf(a),kb=keyOf(b);
                int va=ka==null?99:ka,vb=kb==null?99:kb;
                if(va!=vb)return Integer.compare(va,vb);
                return a.value.compareTo(b.value);
            });
            JPanel band=new JPanel(new BorderLayout(12,0));
            band.setOpaque(false);
            JLabel name=new JLabel(tierName);
            name.setIcon(new Dot(tierColor(tierName)));
            name.setFont(regular.deriveFont(Font.BOLD,13f));
            name.setForeground(tierColor(tierName));
            name.setPreferredSize(new Dimension(102,34));
            band.add(name,BorderLayout.WEST);
            JPanel chipBox=new JPanel();
            chipBox.setLayout(new BoxLayout(chipBox,BoxLayout.Y_AXIS));
            chipBox.setOpaque(false);
            JPanel line=null;int lineWidth=0;
            for(Tag t:list){
                Btn b=chip(t.value,()->choose(t,now(),false));
                Integer k=keyOf(t);
                if(k!=null){
                    b.badge=symbol(k);
                    b.setToolTipText(t+"   ·   "+combo(symbol(k))+"   ·   右键配置");
                }else{
                    b.setForeground(new Color(104,120,134));
                    b.setToolTipText(t+"   ·   未绑定快捷键   ·   右键配置");
                }
                b.addMouseListener(new MouseAdapter(){
                    public void mousePressed(MouseEvent e){
                        if(SwingUtilities.isRightMouseButton(e))run(()->configure(t));
                    }
                });
                chipByTag.put(t,b);
                int w=b.getPreferredSize().width+8;
                if(line!=null&&lineWidth+w>avail){chipBox.add(line);line=null;lineWidth=0;}
                if(line==null){line=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0));line.setOpaque(false);line.setAlignmentX(0f);}
                line.add(b);lineWidth+=w;
            }
            if(line!=null)chipBox.add(line);
            chipBox.setAlignmentX(0f);chipBox.setMaximumSize(new Dimension(Integer.MAX_VALUE,220));
            band.add(chipBox,BorderLayout.CENTER);
            band.setBorder(BorderFactory.createMatteBorder(0,0,1,0,new Color(234,238,242)));
            band.setAlignmentX(0f);
            band.setMaximumSize(new Dimension(Integer.MAX_VALUE,220));
            marks.add(band);
        }
        if(chipByTag.isEmpty()){
            JPanel line=panel(new FlowLayout(FlowLayout.LEFT,0,0));
            line.add(button("＋ 添加标签",()->configure(null)));
            line.setAlignmentX(0f);
            marks.add(line);
        }
        marks.revalidate();marks.repaint();
    }
    void updateKeys(){
        chipByTag.clear();buildBands(true);
    }

    void rememberRecent(Tag tag){
        recents.remove(tag);recents.add(tag);
        while(recents.size()>6){var it=recents.iterator();it.next();it.remove();}
        saver.restart();
    }
    void fillPicker(String text){
        String q=norm(text);
        DefaultListModel<Object> model=(DefaultListModel<Object>)pickList.getModel();
        model.clear();Tag first=null;
        List<Tag> pool=tags.stream().filter(t->layers.contains(t.tier)).toList();
        if(q.isEmpty()){
            List<Tag> recent=recents.stream().filter(pool::contains).limit(6).toList();
            if(!recent.isEmpty()){
                model.addElement("最近使用");
                for(Tag t:recent){model.addElement(t);if(first==null)first=t;}
            }
        }
        for(String name:layers){
            List<Tag> group=pool.stream().filter(t->t.tier.equals(name)&&
                (q.isEmpty()||norm(t.value).contains(q)||norm(t.tier+t.value).contains(q))).toList();
            if(group.isEmpty())continue;
            if(q.isEmpty())model.addElement(name);
            for(Tag t:group){model.addElement(t);if(first==null)first=t;}
        }
        if(first==null)model.addElement("没有匹配的标签");
        else pickList.setSelectedValue(first,true);
    }
    void movePick(int dir){
        ListModel<Object> m=pickList.getModel();
        int i=pickList.getSelectedIndex();
        if(i<0)i=dir>0?-1:0;
        for(int n=i+dir;n>=0&&n<m.getSize();n+=dir){
            if(m.getElementAt(n) instanceof Tag){pickList.setSelectedIndex(n);pickList.ensureIndexIsVisible(n);return;}
        }
    }
    void openPicker(boolean selected){
        if(pickerOpen){closePicker();return;}
        if(selected){
            long a=num(selection(),"getBeginTime"),b=num(selection(),"getEndTime");
            check(b>a,"请先在 ELAN 时间轴拖出选区");
            pickTitle.setText("标注选区   "+tm(a)+"  –  "+tm(b));
        }else pickTitle.setText("选择标签，开始或结束计时");
        pickSelection=selected;
        query.setText("");fillPicker("");
        root.remove(center);root.add(picker,BorderLayout.CENTER);
        picker.setVisible(true);pickerOpen=true;
        root.revalidate();root.repaint();
        query.requestFocusInWindow();
    }
    void closePicker(){
        if(!pickerOpen)return;
        pickerOpen=false;picker.setVisible(false);
        root.remove(picker);root.add(center,BorderLayout.CENTER);
        root.revalidate();root.repaint();play.requestFocusInWindow();
    }
    void pickConfirm(){
        Object chosen=pickList.getSelectedValue();
        if(!(chosen instanceof Tag)){
            ListModel<Object> m=pickList.getModel();
            for(int n=Math.max(0,pickList.getSelectedIndex());n<m.getSize();n++){
                if(m.getElementAt(n) instanceof Tag){chosen=m.getElementAt(n);pickList.setSelectedIndex(n);break;}
            }
        }
        check(chosen instanceof Tag,"请先选择一个标签");
        Tag t=(Tag)chosen;
        if(pickSelection){
            long a=num(selection(),"getBeginTime"),b=num(selection(),"getEndTime");
            check(b>a,"选区已失效，请重新在 ELAN 时间轴拖出选区");
            insert(new Span(t,a,b),true);pin=finish=-1;
        }else choose(t,now(),false);
        closePicker();
    }
    void cancelRun(Run r){
        opened.remove(r.tag.tier);
        say("已取消计时 · "+r.tag);
    }
    void finishAll(){
        check(!opened.isEmpty(),"没有计时中的标签");
        long t=now();
        StringBuilder sb=new StringBuilder();
        for(Run r:opened.values()){
            Span s=new Span(r.tag,r.a,t);validate(s);
            sb.append(tm(s.a)).append("  –  ").append(tm(s.b)).append("    ").append(r.tag).append('\n');
        }
        if(JOptionPane.showConfirmDialog(dialog,"将写入 "+opened.size()+" 条：\n"+sb+"确认写入？",
            "结束全部计时",JOptionPane.YES_NO_OPTION,JOptionPane.PLAIN_MESSAGE)!=JOptionPane.YES_OPTION)return;
        closeRuns("全部",t,false);
    }
    void toggleRewind(){
        rewindOn=!rewindOn;rewind.lit(rewindOn);saver.restart();
        say(rewindOn?"写入选区后将回到选区起点":"已关闭写后回到选区起点");
    }
    void refreshRuns(long pos){
        StringBuilder key=new StringBuilder();
        for(Run r:opened.values())key.append(pair(r.tag)).append('@').append(r.a).append('|');
        if(!key.toString().equals(runsKey)){
            runsKey=key.toString();runLabels.clear();runsPanel.removeAll();
            for(Run r:opened.values()){
                JPanel item=new JPanel(new BorderLayout(6,0));
                item.setBackground(Color.WHITE);
                item.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(230,235,240)),
                    BorderFactory.createEmptyBorder(3,8,3,4)));
                item.add(new JLabel(new Dot(tierColor(r.tag.tier))),BorderLayout.WEST);
                JLabel l=new JLabel();l.setFont(regular.deriveFont(12f));l.setForeground(ink);
                item.add(l,BorderLayout.CENTER);
                Btn drop=new Btn("×",()->run(()->cancelRun(r)));
                drop.setFocusable(false);drop.setFont(regular.deriveFont(12f));drop.setPreferredSize(new Dimension(20,20));
                item.add(drop,BorderLayout.EAST);
                item.setToolTipText(tm(r.a)+"  "+r.tag);
                runsPanel.add(item);runLabels.add(l);
            }
            runsPanel.revalidate();runsPanel.repaint();
        }
        int i=0;
        for(Run r:opened.values()){
            long ms=Math.max(0,pos-r.a);
            runLabels.get(i++).setText(r.tag.value+"  "+String.format(Locale.ROOT,"%.1fs",ms/1000.0));
        }
    }
    void configure(Tag initial){
        if(playing())setPlay(false);
        new Editor(initial).setVisible(true);
        play.requestFocusInWindow();
    }
    class Editor extends JDialog{
        final JComboBox<String> tierBox=new JComboBox<>(),binding=new JComboBox<>();
        final JList<Tag> items=new JList<>();
        final JTextField name=new JTextField();
        final JComboBox<String> modifier=new JComboBox<>(new String[]{"Alt","Ctrl + Alt"});
        void modifierDefault(){
            int idx=binding.getSelectedIndex();
            modifier.setEnabled(idx>0);
            modifier.setSelectedIndex(idx>0&&withCtrl(SHORTCUTS.substring(idx-1,idx))?1:0);
        }
        final JLabel notice=label(" ",false);
        final Btn remove=new Btn("移除标签",()->safe(this::removeTag));
        final Btn save=new Btn("保存标签",()->safe(this::saveTag));
        boolean loading;
        String layer(){return (String)tierBox.getSelectedItem();}
        String hotkey(Tag t){
            for(var e:keys.entrySet())if(e.getValue().equals(t))return symbol(e.getKey());
            return null;
        }
        interface Job{void apply()throws Exception;}
        void safe(Job j){
            try{j.apply();}
            catch(Exception e){
                notice.setForeground(new Color(167,55,31));notice.setText(e.getMessage());notice.setToolTipText(e.getMessage());
                raise(e.getMessage());
                if(!(e instanceof IllegalArgumentException))log(e);
            }
        }
        void message(String s){notice.setForeground(green);notice.setText(s);notice.setToolTipText(s);}
        void refresh(String tierName,Tag selected){
            loading=true;tierBox.removeAllItems();layers=layerNames();
            for(String t:layers)tierBox.addItem(t);
            if(layers.contains(tierName))tierBox.setSelectedItem(tierName);
            loading=false;showTags(selected);
        }
        void showTags(Tag selected){
            loading=true;
            items.setListData(tags.stream().filter(t->t.tier.equals(layer())).toArray(Tag[]::new));
            if(selected!=null)items.setSelectedValue(selected,true);
            else if(items.getModel().getSize()>0)items.setSelectedIndex(0);
            loading=false;fill();
        }
        void fill(){
            Tag t=items.getSelectedValue();name.setText(t==null?"":t.value);
            remove.setEnabled(t!=null);save.setText(t==null?"添加标签":"保存修改");
            String key=hotkey(t);binding.removeAllItems();binding.addItem("不绑定快捷键");
            for(char ch:SHORTCUTS.toCharArray()){
                String k=String.valueOf(ch);Tag other=keys.get(code(k));
                binding.addItem(k+(other==null?"":"     "+other));
            }
            binding.setSelectedIndex(key==null?0:SHORTCUTS.indexOf(key)+1);
            message(t==null?"输入新标签名称，再选择快捷键":"修改仅影响随标，已有标注保持原文");
        }
        void layerDialog(boolean rename)throws Exception{
            String old=layer();
            if(rename)check(old!=null,"请先选择标注层");
            String s=(String)JOptionPane.showInputDialog(this,rename?"修改当前 ELAN 项目的层名":"在当前 ELAN 项目增加独立时间层",
                rename?"标注层更名":"新增标注层",JOptionPane.PLAIN_MESSAGE,null,null,rename?old:"");
            if(s==null)return;
            s=s.strip();check(!s.isEmpty()&&!s.contains("\t"),"请输入有效的层名");
            if(rename){if(s.equals(old))return;renameLayer(old,s);}
            else{createLayer(s);layers=layerNames();updateKeys();}
            refresh(s,null);message("已更新 ELAN 标注层，记得保存项目");
        }
        void saveTag()throws Exception{
            check(layer()!=null,"请先新建标注层");
            ensureTier(new Tag(layer(),""));
            String value=name.getText().strip();
            check(!value.isEmpty()&&!value.contains("\t"),"请输入有效的标签名");
            Tag old=items.getSelectedValue(),next=new Tag(layer(),value);
            check(next.equals(old)||!tags.contains(next),"该标签已存在，请在左边选中它");
            int i=binding.getSelectedIndex();
            String k=i<=0?null:SHORTCUTS.substring(i-1,i);
            Tag other=k==null?null:keys.get(code(k));
            if(other!=null&&!other.equals(old)&&JOptionPane.showConfirmDialog(this,
                combo(k)+" 已绑定「"+other+"」。\n改为「"+next+"」吗？","替换快捷键",
                JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE)!=JOptionPane.YES_OPTION)return;
            editTag(old,next,k,modifier.getSelectedIndex()==1);showTags(next);message("已保存   "+next+(k==null?"":"   ·   "+combo(k)));
            say("已更新标签  ·  "+next);
        }
        void removeTag()throws Exception{
            Tag t=items.getSelectedValue();if(t==null)return;
            if(JOptionPane.showConfirmDialog(this,"从随标移除「"+t+"」及绑定？\nELAN 中的标注将保留。",
                "移除标签",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            editTag(t,null,null,false);showTags(null);message("已移除，可重新添加同名标签");
        }
        Editor(Tag initial){
            super(dialog,"随标   /   标注设置",true);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            JPanel root=new JPanel(new BorderLayout(0,14));root.setBorder(BorderFactory.createEmptyBorder(16,18,16,18));
            root.setBackground(paper);setContentPane(root);
            JPanel header=panel(new BorderLayout(10,0));header.add(label("标注层",true),BorderLayout.WEST);
            tierBox.setFont(regular);tierBox.setPrototypeDisplayValue("选择标注层");header.add(tierBox);
            JPanel ops=grid(2);ops.add(new Btn("＋ 新建层",()->safe(()->layerDialog(false))));
            ops.add(new Btn("更名",()->safe(()->layerDialog(true))));ops.setPreferredSize(new Dimension(164,34));
            header.add(ops,BorderLayout.EAST);root.add(header,BorderLayout.NORTH);
            JPanel main=grid(2);root.add(main);
            JPanel left=panel(new BorderLayout(0,8));
            items.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);items.setFixedCellHeight(33);
            items.setFont(regular);items.setSelectionBackground(soft);items.setSelectionForeground(green);
            items.setCellRenderer(new DefaultListCellRenderer(){
                public Component getListCellRendererComponent(JList<?> list,Object value,int idx,boolean sel,boolean focus){
                    Tag t=(Tag)value;String k=hotkey(t);
                    super.getListCellRendererComponent(list,"  "+t.value+(k==null?"":"     ·   "+combo(k)),idx,sel,false);
                    setToolTipText(t.toString());return this;
                }
            });
            left.add(new JScrollPane(items));
            Btn add=new Btn("＋ 新标签",()->{items.clearSelection();fill();name.requestFocusInWindow();});
            height(add,34);left.add(add,BorderLayout.SOUTH);main.add(left);
            Stack right=new Stack();right.setBorder(BorderFactory.createEmptyBorder(0,10,0,0));main.add(right);
            name.setFont(regular.deriveFont(15f));binding.setFont(regular);binding.setMaximumRowCount(11);
            row(right,label("标签名称",true),24);space(right,4);row(right,name,35);space(right,12);
            row(right,label("快捷键",true),24);space(right,4);modifier.setFont(regular);modifier.setPreferredSize(new Dimension(100,35));
            binding.addActionListener(e->modifierDefault());
            JPanel shortcut=panel(new BorderLayout(6,0));shortcut.add(modifier,BorderLayout.WEST);
            shortcut.add(binding);row(right,shortcut,35);space(right,6);
            row(right,label("ELAN 用组合键，随标可直接按单键",false),22);
            right.add(Box.createVerticalGlue());
            JPanel buttons=grid(2);buttons.add(remove);save.setBackground(green);buttons.add(save);row(right,buttons,34);
            JPanel foot=panel(new BorderLayout(10,0));foot.add(notice);
            Btn done=new Btn("关闭",this::dispose);done.setPreferredSize(new Dimension(84,33));foot.add(done,BorderLayout.EAST);
            root.add(foot,BorderLayout.SOUTH);
            tierBox.addActionListener(e->{if(!loading)showTags(null);});
            items.addListSelectionListener(e->{if(!loading&&!e.getValueIsAdjusting())fill();});
            name.addActionListener(e->safe(this::saveTag));
            refresh(initial==null?(keys.isEmpty()?"":keys.get(keys.keySet().iterator().next()).tier):initial.tier,initial);
            setMinimumSize(new Dimension(510,390));setSize(620,445);setLocationRelativeTo(frame);
        }
    }
    final Properties layout=new Properties();
    final Path geometry=HOME.resolve("live-window.properties");
    final javax.swing.Timer saver=new javax.swing.Timer(350,e->saveLayout());
    Rectangle work(GraphicsConfiguration gc){
        Rectangle b=gc.getBounds();Insets in=Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(b.x+in.left,b.y+in.top,b.width-in.left-in.right,b.height-in.top-in.bottom);
    }
    int metric(String key,int def){
        try{return Integer.parseInt(layout.getProperty(key));}catch(Exception e){return def;}
    }
    void saveLayout(){
        if(!dialog.isDisplayable())return;
        Rectangle r=dialog.getBounds();
        layout.setProperty("side",Boolean.toString(Math.abs(r.x-frame.getX()-frame.getWidth()-5)<10));
        layout.setProperty("x",""+r.x);layout.setProperty("y",""+r.y);
        layout.setProperty("w",""+r.width);layout.setProperty("h",""+r.height);
        layout.setProperty("rewind",""+rewindOn);
        int i=0;for(Tag t:recents)layout.setProperty("recent:"+i++,pair(t));
        while(i<6)layout.remove("recent:"+i++);
        try{store(layout,geometry);}catch(IOException ex){log(ex);}
    }
    void loadLayout(){
        if(Files.exists(geometry))try(Reader r=Files.newBufferedReader(geometry)){layout.load(r);}catch(Exception e){log(e);}
        for(int i=0;i<6;i++){
            String v=layout.getProperty("recent:"+i);if(v==null)continue;
            String[] parts=v.split("\t",2);if(parts.length==2)recents.add(new Tag(parts[0],parts[1]));
        }
    }
    void restore(){
        rewindOn=Boolean.parseBoolean(layout.getProperty("rewind","true"));rewind.lit(rewindOn);
        Rectangle b=work(frame.getGraphicsConfiguration());
        Point origin=new Point(metric("x",Integer.MIN_VALUE),metric("y",Integer.MIN_VALUE));
        boolean known=false;
        for(GraphicsDevice d:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()){
            Rectangle screen=work(d.getDefaultConfiguration());
            if(screen.contains(origin)){b=screen;known=true;break;}
        }
        int w=Math.max(660,Math.min(metric("w",660),b.width));
        int h=Math.max(360,Math.min(metric("h",620),b.height));
        int x=b.x+b.width-w,y=b.y;
        if(known){x=Math.min(origin.x,x);y=Math.min(origin.y,b.y+b.height-h);}
        else if(frame.getX()+frame.getWidth()>x&&frame.getX()-b.x>=w)x=b.x;
        dialog.setBounds(x,y,w,h);
        saver.setRepeats(false);
        dialog.addComponentListener(new ComponentAdapter(){
            public void componentMoved(ComponentEvent e){saver.restart();}
            public void componentResized(ComponentEvent e){saver.restart();}
        });
    }
    SuiBiaoLive(JFrame frame,Object vm)throws Exception{
        this.frame=frame;this.vm=vm;doc=call(vm,"getTranscription");layers=layerNames();loadLayout();readTags();
        dialog=new JDialog(frame,"随标   ·   "+str(doc,"getName"),false);
        dialog.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
        dialog.setResizable(true);dialog.setMinimumSize(new Dimension(660,400));
        dialog.addWindowListener(new WindowAdapter(){
            public void windowClosing(WindowEvent e){if(inputTime>=0)leave(false);saveLayout();}
        });
        root=new JPanel(new BorderLayout(0,10));root.setBorder(BorderFactory.createEmptyBorder(10,14,10,14));
        root.setBackground(paper);dialog.setContentPane(root);
        Stack head=new Stack();root.add(head,BorderLayout.NORTH);
        JLabel warnIcon=new JLabel(new Warn());
        alertText.setFont(regular.deriveFont(Font.BOLD,13f));alertText.setForeground(new Color(150,35,25));
        alertText.setBorder(BorderFactory.createEmptyBorder(0,4,0,0));
        Btn dismiss=new Btn("×",()->alert.setVisible(false));
        dismiss.setFocusable(false);dismiss.setFont(regular.deriveFont(14f));dismiss.setPreferredSize(new Dimension(26,26));
        alert.add(warnIcon,BorderLayout.WEST);alert.add(alertText,BorderLayout.CENTER);alert.add(dismiss,BorderLayout.EAST);
        row(head,alert,40);alert.setVisible(false);
        Btn help=button("用法",this::showHelp);help.setToolTipText("三步上手，看懂每个区域");
        Btn setup=button("设置",()->configure(null));setup.setBackground(soft);setup.setForeground(green);
        help.flat=true;help.setForeground(muted);help.setFont(regular.deriveFont(12f));help.setBorder(BorderFactory.createEmptyBorder(4,9,4,9));
        JPanel barRight=grid(2);barRight.add(help);barRight.add(setup);
        JPanel jumpBox=panel(new FlowLayout(FlowLayout.LEFT,6,0));
        JLabel jumpLabel=new JLabel("跳转");jumpLabel.setForeground(muted);jumpLabel.setFont(regular.deriveFont(12f));jumpBox.add(jumpLabel);
        jump.setFont(regular);jump.setPreferredSize(new Dimension(130,26));
        jump.setToolTipText("输入时间后回车，例如 01:39.000 或 65.25");
        Runnable jumpTo=()->{String s=jump.getText().trim();check(!s.isEmpty(),"请输入时间，例如 01:39.000");seek(parse(s));jump.setText("");};
        jump.addActionListener(e->run(jumpTo));
        jumpBox.add(jump);
        Btn go=chip(" 跳转 ",()->run(jumpTo));go.setBackground(green);go.setPreferredSize(new Dimension(54,26));
        jumpBox.add(go);
        JPanel bar=panel(new BorderLayout(6,0));bar.add(jumpBox,BorderLayout.WEST);bar.add(barRight,BorderLayout.EAST);
        row(head,bar,28);space(head,8);
        JPanel clock=panel(new BorderLayout(10,0));
        JPanel clockLeft=panel(new FlowLayout(FlowLayout.LEFT,8,0));
        time.setFont(new Font("Consolas",Font.BOLD,26));time.setForeground(ink);clockLeft.add(time);
        state.setFont(regular.deriveFont(13f));state.setForeground(muted);clockLeft.add(state);
        clock.add(clockLeft,BorderLayout.WEST);
        JPanel clockRight=panel(new FlowLayout(FlowLayout.LEFT,6,0));
        Btn markStart=chip("起点 I",()->execute("起点",now()));
        markStart.setToolTipText("记下当前时刻为选区起点（快捷键 I）");
        Btn markEnd=chip("终点 O",()->execute("终点",now()));
        markEnd.setToolTipText("记下当前时刻为选区终点，并同步到 ELAN（快捷键 O）");
        clockRight.add(markStart);clockRight.add(markEnd);
        play=button("播放",()->setPlay(!playing()));play.setBackground(green);play.setPreferredSize(new Dimension(74,32));
        clockRight.add(play);
        clock.add(clockRight,BorderLayout.EAST);row(head,clock,38);space(head,4);
        JPanel ctx=panel(new BorderLayout(8,0));
        range.setFont(regular.deriveFont(12f));range.setForeground(muted);ctx.add(range,BorderLayout.WEST);
        here.setFont(regular.deriveFont(12f));here.setForeground(muted);ctx.add(here,BorderLayout.CENTER);
        info.setFont(regular.deriveFont(12f));info.setForeground(muted);ctx.add(info,BorderLayout.EAST);
        row(head,ctx,20);
        center=panel(new BorderLayout(0,8));
        JLabel markTitle=new JLabel("标注");markTitle.setFont(regular.deriveFont(Font.BOLD,13f));markTitle.setForeground(ink);
        markHead.add(markTitle,BorderLayout.WEST);
        countLabel.setFont(regular.deriveFont(12f));countLabel.setForeground(muted);markHead.add(countLabel,BorderLayout.EAST);
        center.add(markHead,BorderLayout.NORTH);
        marks.setLayout(new BoxLayout(marks,BoxLayout.Y_AXIS));marks.setOpaque(false);
        marksScroll.getViewport().addComponentListener(new ComponentAdapter(){public void componentResized(ComponentEvent e){buildBands();}});
        center.add(marksScroll,BorderLayout.CENTER);
        root.add(center,BorderLayout.CENTER);
        updateKeys();
        lower.setLayout(new BoxLayout(lower,BoxLayout.Y_AXIS));lower.setOpaque(false);
        JPanel timingHeadBox=panel(new FlowLayout(FlowLayout.LEFT,6,0));timingHeadBox.setOpaque(false);
        timingHeadBox.setPreferredSize(new Dimension(252,38));
        timingHeadBox.add(timingHead);
        timingHeadBox.add(chip("结束全部",this::finishAll));
        timingHeadBox.add(chip("取消全部",()->{
            if(!opened.isEmpty()&&JOptionPane.showConfirmDialog(dialog,"放弃 "+opened.size()+" 个未结束的计时？","取消全部计时",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            closeRuns("全部",now(),true);
        }));
        runsPanel.setLayout(new Wrap());runsPanel.setOpaque(false);
        timingRow.add(timingHeadBox,BorderLayout.WEST);timingRow.add(runsPanel,BorderLayout.CENTER);
        timingRow.setVisible(false);row(lower,timingRow,38);
        JPanel pickHeadBox=panel(new FlowLayout(FlowLayout.LEFT,0,0));pickHeadBox.setOpaque(false);
        pickHeadBox.setPreferredSize(new Dimension(72,38));pickHeadBox.add(pickHead);
        chipsPick.add(chip("标选区",()->openPicker(true)));
        chipsPick.add(chip("标签库",()->openPicker(false)));
        rewind.chip=true;rewind.setBorder(BorderFactory.createEmptyBorder(7,12,7,12));rewind.setFont(regular.deriveFont(14f));
        rewind.setHorizontalAlignment(SwingConstants.LEFT);
        rewind.setToolTipText("写入选区后，播放位置回到选区起点，方便反复观看同一段");
        chipsPick.add(rewind);
        chipsPick.add(chip("清除选区",()->execute("清除区间",now())));
        chipsPick.add(chip("选区起点",()->{long a=num(selection(),"getBeginTime"),b=num(selection(),"getEndTime");check(b>a,"请先在 ELAN 时间轴拖出选区");seek(a);}));
        pickRow.add(pickHeadBox,BorderLayout.WEST);pickRow.add(chipsPick,BorderLayout.CENTER);
        row(lower,pickRow,38);
        JPanel toolHeadBox=panel(new FlowLayout(FlowLayout.LEFT,0,0));toolHeadBox.setOpaque(false);
        toolHeadBox.setPreferredSize(new Dimension(72,38));toolHeadBox.add(toolHead);
        chipsTools.add(chip("撤销",()->nativeAction("撤销")));
        chipsTools.add(chip("重做",()->nativeAction("重做")));
        chipsTools.add(chip("保存项目",()->nativeAction("保存")));
        chipsTools.add(chip("−1 秒",()->seek(Math.max(0,now()-1000))));
        chipsTools.add(chip("−40 ms",()->seek(Math.max(0,now()-40))));
        chipsTools.add(chip("+40 ms",()->seek(Math.min(duration(),now()+40))));
        chipsTools.add(chip("+1 秒",()->seek(Math.min(duration(),now()+1000))));
        toolRow.add(toolHeadBox,BorderLayout.WEST);toolRow.add(chipsTools,BorderLayout.CENTER);
        row(lower,toolRow,38);
        Stack foot=new Stack();root.add(foot,BorderLayout.SOUTH);
        row(foot,lower,128);
        JPanel cmdRow=panel(new BorderLayout(6,0));
        JLabel cmdLabel=new JLabel("指令");cmdLabel.setForeground(muted);cmdLabel.setFont(regular.deriveFont(12f));
        cmdRow.add(cmdLabel,BorderLayout.WEST);
        input.setFont(regular.deriveFont(14f));input.setToolTipText("刚才3秒 微笑、选区 教师提问、跳到 01:39");
        input.addActionListener(e->run(this::submit));
        input.addFocusListener(new FocusAdapter(){
            public void focusGained(FocusEvent e){anchor();}
            public void focusLost(FocusEvent e){releaseAnchor();}
        });
        cmdRow.add(input,BorderLayout.CENTER);
        Btn ok=new Btn(" 执行 ",()->run(this::submit));ok.setFocusable(false);ok.setBackground(green);
        cmdRow.add(ok,BorderLayout.EAST);row(foot,cmdRow,32);
        status.setFont(regular.deriveFont(12f));row(foot,scroll(status),34);
        say("点标签开始计时，再点结束  ·  右键标签可配置\n在 ELAN 时间轴拖出选区，点“标选区”写入，写完自动回到选区起点");
        pickTitle.setBorder(BorderFactory.createEmptyBorder(2,2,4,2));
        query.setFont(regular);query.setToolTipText("输入层名或标签名筛选，↑ ↓ 选择，回车确定，Esc 关闭");
        query.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){fillPicker(query.getText());}
            public void removeUpdate(DocumentEvent e){fillPicker(query.getText());}
            public void changedUpdate(DocumentEvent e){fillPicker(query.getText());}
        });
        query.addActionListener(e->run(this::pickConfirm));
        query.addKeyListener(new KeyAdapter(){
            public void keyPressed(KeyEvent e){
                int code=e.getKeyCode();
                if(code==KeyEvent.VK_DOWN){movePick(1);e.consume();}
                else if(code==KeyEvent.VK_UP){movePick(-1);e.consume();}
            }
        });
        pickList.setFont(regular);pickList.setFixedCellHeight(28);pickList.setFocusable(false);
        pickList.setSelectionBackground(soft);pickList.setSelectionForeground(green);
        pickList.setCellRenderer(new DefaultListCellRenderer(){
            public Component getListCellRendererComponent(JList<?> list,Object value,int idx,boolean sel,boolean focus){
                if(value instanceof Tag t){
                    String k=null;for(var entry:keys.entrySet())if(entry.getValue().equals(t))k=combo(symbol(entry.getKey()));
                    super.getListCellRendererComponent(list,"   "+t.value+(k==null?"":"     ·   "+k),idx,sel,false);
                    setFont(regular);setForeground(ink);
                }else{
                    super.getListCellRendererComponent(list,"  "+value,idx,false,false);
                    setFont(regular.deriveFont(Font.BOLD,12f));setForeground(muted);setBackground(paper);
                }
                return this;
            }
        });
        pickList.addMouseListener(new MouseAdapter(){
            public void mouseClicked(MouseEvent e){if(e.getClickCount()==2)run(SuiBiaoLive.this::pickConfirm);}
        });
        JPanel pickButtons=grid(2);
        Btn pickCancel=new Btn("取消",()->run(this::closePicker)),pickOk=new Btn("确定",()->run(this::pickConfirm));
        pickOk.setBackground(green);pickButtons.add(pickCancel);pickButtons.add(pickOk);
        JPanel pickMid=panel(new BorderLayout(0,6));pickMid.add(query,BorderLayout.NORTH);pickMid.add(scroll(pickList),BorderLayout.CENTER);
        picker.setBorder(BorderFactory.createEmptyBorder(2,2,2,2));
        picker.add(pickTitle,BorderLayout.NORTH);picker.add(pickMid,BorderLayout.CENTER);picker.add(pickButtons,BorderLayout.SOUTH);
        picker.setVisible(false);
        restore();
        pulse=new javax.swing.Timer(100,e->{
            if(!dialog.isVisible()||call(frame,"getViewerManager")!=vm)return;
            try{tick();}catch(Exception ex){((javax.swing.Timer)e.getSource()).stop();log(ex);status.setText("同步异常 · "+ex.getMessage());}
        });
        dialog.setVisible(true);play.requestFocusInWindow();pulse.start();
    }
    static final Set<Integer> down=new HashSet<>();
    static boolean dispatch(KeyEvent e){
        int code=e.getKeyCode();
        if(e.getID()==KeyEvent.KEY_RELEASED){down.remove(code);return false;}
        if(e.getID()!=KeyEvent.KEY_PRESSED||e.isAltGraphDown())return false;
        Window focused=KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusedWindow();
        for(SuiBiaoLive h:windows.values()){
            boolean helper=focused==h.dialog;
            if(!helper&&focused!=h.frame)continue;
            if(!h.dialog.isEnabled()||!h.frame.isEnabled())return false;
            if(h.pickerOpen){
                if(helper&&code==KeyEvent.VK_ESCAPE){h.closePicker();return true;}
                if(helper&&code==KeyEvent.VK_ENTER&&e.getComponent() instanceof JButton b){b.doClick();return true;}
                return false;
            }
            if(e.getComponent() instanceof JTextComponent){
                if(helper&&code==KeyEvent.VK_ESCAPE){h.run(()->h.leave(true));return true;}
                return false;
            }
            if(helper&&e.getModifiersEx()==InputEvent.CTRL_DOWN_MASK&&(code==KeyEvent.VK_S||code==KeyEvent.VK_Z||code==KeyEvent.VK_Y)){
                if(down.add(code))h.run(()->h.nativeAction(code==KeyEvent.VK_S?"保存":code==KeyEvent.VK_Z?"撤销":"重做"));
                return true;
            }
            if(!helper&&!e.isAltDown())return false;
            if(e.isMetaDown()||e.isShiftDown())return false;
            int n=code>=96&&code<=105?code-96:code-48;
            Runnable op;
            int id=n>=1&&n<=9?n:code;
            if((n>=1&&n<=9||code>='A'&&code<='Z')&&h.keys.containsKey(id)){
                if(e.isAltDown()?e.isControlDown()!=h.withCtrl(symbol(id)):e.isControlDown())return false;
                op=()->h.choose(h.keys.get(id),h.now(),false);
            }
            else if(e.isControlDown())return false;
            else if(code==KeyEvent.VK_ENTER&&e.isAltDown())op=h::textMode;
            else if(code==KeyEvent.VK_ENTER&&helper&&e.getComponent() instanceof JButton b)op=b::doClick;
            else if(n==0)op=()->h.execute("0",h.now());
            else if(helper&&code==KeyEvent.VK_SPACE)op=()->h.setPlay(!h.playing());
            else if(helper&&(code==KeyEvent.VK_I||code==KeyEvent.VK_O))op=()->h.execute(code==KeyEvent.VK_I?"起点":"终点",h.now());
            else return false;
            if(down.add(code))h.run(op);
            return true;
        }
        return false;
    }
}
