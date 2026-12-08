package br.com.financeiropro.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.text.DateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Native shell: stable navigation, independent status updates and cached monthly views. */
final class NativeUi {
    private static final Locale BR=new Locale("pt","BR");
    private static final String[] TABS={"Início","Lançamentos","Carteiras","Análises","Mais"};
    private static final String[] FILTERS={"Todos","Receitas","Despesas","Liquidados","Pendentes","Despesas pagas","Despesas pendentes"};
    private final Activity a;
    private final Runnable sync,logout,checkUpdates;
    interface DraftSaver {void save(NativeDraft draft,java.util.function.Consumer<String> result);}
    private final DraftSaver saver;
    interface MutationSaver {void save(String id,long revision,String action,NativeDraft draft,java.util.function.Consumer<String> result);}
    interface MutationDiscarder {void discard(String operation,java.util.function.Consumer<String> result);}
    private final MutationSaver mutationSaver;private final MutationDiscarder discarder;
    interface WalletSaver {void save(String kind,String source,String destination,String amount,String date,String target,java.util.function.Consumer<String> result);}
    private final WalletSaver walletSaver;private JSONObject walletData,cardData;
    interface CardSaver {void save(JSONObject payload,java.util.function.Consumer<String> result);}
    private final CardSaver cardSaver;
    interface InvoiceSaver {void save(String kind,JSONObject payload,android.net.Uri receipt,java.util.function.Consumer<String> result);}
    interface BudgetSaver {void save(JSONObject payload,java.util.function.Consumer<String> result);}
    private final BudgetSaver budgetSaver;
    private final BudgetSaver reminderSaver;
    private final BudgetSaver recurringSaver;
    interface ReportExporter {void export(NativeReport.Criteria criteria,java.util.function.Consumer<String> result);}
    private final ReportExporter reportExporter;
    interface InboxReader {void read(String id,int page,java.util.function.Consumer<String> result);}
    interface ReceiptOperator {void run(String id,long revision,android.net.Uri uri,boolean view,java.util.function.Consumer<String> result);}
    interface ExpensePayment {void run(String id,long revision,android.net.Uri uri,BigDecimal amount,boolean changed,java.util.function.Consumer<String> result);}
    private final InboxReader inboxReader;private final ReceiptOperator receiptOperator;private final ExpensePayment expensePayment;
    private final BudgetSaver adminSaver;
    private boolean adminOpen=false,adminVisible=false;private int adminPage=0,memberPage=0;private String adminTable="all",adminOperation="all";
    private boolean inboxOpen=false;private int inboxPage=0;
    private boolean recurringOpen=false;private int recurringPage=0;
    private boolean historyOpen=false;private int historyPage=0;private String historyTerm="",historyType="all",historyStatus="all";
    interface GoalSaver {void save(JSONObject payload,java.util.function.Consumer<String> result);}
    private final GoalSaver goalSaver;private JSONObject goalData;private boolean goalsOpen=false,calendarOpen=false;private java.time.YearMonth calendarMonth=java.time.YearMonth.now(java.time.ZoneId.of("America/Sao_Paulo"));private LocalDate calendarDay=LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));private String calendarKind="all",calendarStatus="all",calendarWallet=null,calendarCategory=null;private int goalPage=0;
    private final InvoiceSaver invoiceSaver;private JSONObject invoiceData;private android.net.Uri selectedReceipt;private TextView receiptLabel;
    private JSONObject identity;
    private final Map<NativeFinance.Entry,JSONObject> metadata=new IdentityHashMap<>();
    private JSONArray outbox=new JSONArray();
    private TextView queueLine;
    private AlertDialog entryDialog;
    boolean editing(){return entryDialog!=null&&entryDialog.isShowing();}
    private final NumberFormat currency=NumberFormat.getCurrencyInstance(BR);
    private LinearLayout root,nav,body;
    private TextView status,subtitle,refresh,count,empty;
    private ScrollView scroll;
    private ListView list;
    private EntryAdapter adapter;
    private AlertDialog detail;
    private final LinearLayout[] navItems=new LinearLayout[5];
    private final TextView[] navLabels=new TextView[5];
    private final TabIcon[] icons=new TabIcon[5];
    private int selected=0,filter=0,fg,bg,surface,muted,blue,green,red,line;
    private boolean available,busy,dark;
    private String query="",key="",message="",month="",member="",accountEmail="",familyCode="",accountRole="";
    private long validated;
    private List<NativeFinance.Entry> rows=new ArrayList<>();
    NativeUi(Activity activity,Runnable sync,Runnable logout,Runnable checkUpdates,DraftSaver saver,MutationSaver mutationSaver,MutationDiscarder discarder,WalletSaver walletSaver,CardSaver cardSaver,InvoiceSaver invoiceSaver,GoalSaver goalSaver,BudgetSaver budgetSaver,BudgetSaver reminderSaver,BudgetSaver recurringSaver,ReportExporter reportExporter,InboxReader inboxReader,ReceiptOperator receiptOperator,ExpensePayment expensePayment,BudgetSaver adminSaver){this.a=activity;this.sync=sync;this.logout=logout;this.checkUpdates=checkUpdates;this.saver=saver;this.mutationSaver=mutationSaver;this.discarder=discarder;this.walletSaver=walletSaver;this.cardSaver=cardSaver;this.invoiceSaver=invoiceSaver;this.goalSaver=goalSaver;this.budgetSaver=budgetSaver;this.reminderSaver=reminderSaver;this.recurringSaver=recurringSaver;this.reportExporter=reportExporter;this.inboxReader=inboxReader;this.receiptOperator=receiptOperator;this.expensePayment=expensePayment;this.adminSaver=adminSaver;buildShell();}
    static boolean isDark(Context c){
        int mode=c.getSharedPreferences("native_appearance",Context.MODE_PRIVATE).getInt("theme",0);
        return mode==2||(mode==0&&(c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
    }
    private int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private int color(String s){return Color.parseColor(s);}
    private void palette(){
        dark=isDark(a);fg=color(dark?"#F1F5F9":"#172033");bg=color(dark?"#101827":"#F3F6FA");surface=color(dark?"#1C2738":"#FFFFFF");muted=color(dark?"#B6C2D4":"#526078");line=color(dark?"#334155":"#DFE6EF");
        blue=color(dark?"#93C5FD":"#1D4ED8");green=color(dark?"#4ADE80":"#166534");red=color(dark?"#FCA5A5":"#B91C1C");
    }
    private GradientDrawable shape(int fill,int radius,boolean stroke){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));if(stroke)d.setStroke(dp(1),line);return d;
    }
    private void clickStyle(View v,int fill,int radius){v.setBackground(new RippleDrawable(ColorStateList.valueOf(color(dark?"#334155":"#DBEAFE")),shape(fill,radius,false),null));}
    private LinearLayout column(){LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private TextView text(String value,int size,int c,boolean bold){TextView v=new TextView(a);v.setText(value);v.setTextSize(size);v.setTextColor(c);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setIncludeFontPadding(true);return v;}
    private void add(LinearLayout p,View v,int margin){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(margin);p.addView(v,lp);}
    private TextView label(LinearLayout p,String s,int size,int c,boolean bold,int margin){TextView v=text(s,size,c,bold);add(p,v,margin);return v;}
    private void pad(View v,int n){v.setPadding(dp(n),dp(n),dp(n),dp(n));}
    private LinearLayout card(LinearLayout parent,int fill){LinearLayout c=column();c.setBackground(shape(fill,18,fill==surface));pad(c,16);add(parent,c,12);return c;}
    private TextView control(LinearLayout p,String title,Runnable action,boolean primary){
        TextView v=text(title,15,primary?Color.WHITE:blue,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));pad(v,10);
        clickStyle(v,primary?color("#1D4ED8"):surface,12);v.setOnClickListener(w->action.run());v.setFocusable(true);add(p,v,8);return v;
    }
    private void buildShell(){
        palette();root=column();root.setBackgroundColor(bg);
        root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets safe;
            if(android.os.Build.VERSION.SDK_INT>=30){
                safe=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            }else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout header=column();header.setBackgroundColor(surface);header.setPadding(dp(18),dp(12),dp(18),dp(10));add(root,header,0);
        LinearLayout top=row();add(header,top,5);
        LinearLayout brand=column();top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        label(brand,"Financeiro PRO",22,fg,true,0);
        subtitle=label(brand,"Visão familiar",13,muted,false,0);
        refresh=text("↻",29,blue,true);refresh.setGravity(Gravity.CENTER);refresh.setContentDescription("Sincronizar agora");refresh.setFocusable(true);
        clickStyle(refresh,surface,12);top.addView(refresh,new LinearLayout.LayoutParams(dp(48),dp(48)));refresh.setOnClickListener(v->sync.run());
        status=label(header,"",12,muted,true,0);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        queueLine=label(header,"",13,blue,true,0);queueLine.setOnClickListener(v->showQueue());queueLine.setFocusable(true);updateQueueLine();
        body=column();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        nav=row();nav.setBackgroundColor(surface);nav.setPadding(dp(4),dp(4),dp(4),dp(4));add(root,nav,0);
        for(int i=0;i<TABS.length;i++){
            final int tab=i;LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setMinimumHeight(dp(62));item.setPadding(dp(2),dp(5),dp(2),dp(5));item.setFocusable(true);
            item.setContentDescription(TABS[i]);item.setOnClickListener(v->navigate(tab));
            TabIcon icon=new TabIcon(a,i);item.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));
            TextView l=text(TABS[i],11,muted,false);l.setGravity(Gravity.CENTER);l.setMaxLines(2);item.addView(l,new LinearLayout.LayoutParams(-1,-2));
            nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));navItems[i]=item;navLabels[i]=l;icons[i]=icon;
        }
        a.setContentView(root);root.requestApplyInsets();setStatus(message);setBusy(busy);render();
    }
    void setBusy(boolean value){busy=value;if(refresh!=null){refresh.setEnabled(!value);refresh.setAlpha(value?.45f:1f);}}
    void setStatus(String value){message=value;if(status!=null){status.setText(value+(validated>0?"  •  "+DateFormat.getTimeInstance(DateFormat.SHORT,BR).format(new Date(validated)):""));status.setTextColor(value.equals("Sincronizado")?green:muted);}}
    private void updateSubtitle(){subtitle.setText(available?"Visão familiar • "+monthLabel():"Visão familiar • acesso protegido");}
    void hideData(String reason){
        boolean changed=available||!rows.isEmpty();available=false;identity=null;walletData=null;cardData=null;invoiceData=null;goalData=null;goalsOpen=false;calendarOpen=false;recurringOpen=false;recurringPage=0;historyOpen=false;adminOpen=false;adminVisible=false;adminPage=0;memberPage=0;adminTable="all";adminOperation="all";inboxOpen=false;inboxPage=0;historyPage=0;historyTerm="";historyType="all";historyStatus="all";calendarKind="all";calendarStatus="all";calendarWallet=null;calendarCategory=null;goalPage=0;selectedReceipt=null;receiptLabel=null;metadata.clear();rows=new ArrayList<>();outbox=new JSONArray();updateQueueLine();if(entryDialog!=null)entryDialog.dismiss();key="";month="";member="";accountEmail="";familyCode="";accountRole="";validated=0;
        if(detail!=null){detail.dismiss();detail=null;}updateSubtitle();setStatus(reason);if(changed)render();
    }
    void update(JSONObject state,String message,boolean busy){
        setBusy(busy);
        if(!NativeApi.offlineAllowed(state,System.currentTimeMillis())){hideData(message);return;}
        if(NativeReleasePolicy.lostAdmin(accountRole,state.optString("role"))){if(entryDialog!=null)entryDialog.dismiss();if(detail!=null)detail.dismiss();adminOpen=false;adminVisible=false;}
        identity=state;walletData=state.optJSONObject("wallets");cardData=state.optJSONObject("cards");invoiceData=state.optJSONObject("invoices");goalData=state.optJSONObject("goals");
        JSONArray data=state.optJSONArray("rows");outbox=NativeQueue.items(state);String nextKey=state.optString("user")+"|"+state.optString("group")+"|"+state.optString("account_email")+"|"+state.optString("role")+"|"+state.optString("month")+"|"+state.optString("label")+"|"+data.toString()+"|"+outbox.toString()+"|"+(walletData==null?"":walletData.toString())+"|"+(cardData==null?"":cardData.toString())+"|"+(invoiceData==null?"":invoiceData.toString())+"|"+(goalData==null?"":goalData.toString())+"|"+state.optString("calendar","")+"|"+state.optString("intelligence","")+"|"+state.optString("reminder_preferences","")+"|"+state.optString("recurring","")+"|"+state.optString("history","")+"|"+state.optString("inbox","")+"|"+state.optString("admin_snapshot","");
        boolean changed=!available||!key.equals(nextKey);
        available=true;updateQueueLine();validated=state.optLong("validated");month=state.optString("month");accountEmail=NativeProfile.clean(state.optString("account_email",""));member=NativeProfile.display(null,state.optString("label",""),accountEmail);familyCode=NativeIdentity.familyCode(state.optString("group"));accountRole=state.optString("role","");updateSubtitle();setStatus(message);
        if(!changed)return;
        key=nextKey;metadata.clear();List<NativeFinance.Entry> next=new ArrayList<>();
        for(int i=0;i<data.length();i++){JSONObject r=data.optJSONObject(i);if(r==null)continue;
            try{BigDecimal amount=new BigDecimal(r.getString("amount"));NativeFinance.Entry e=new NativeFinance.Entry(r.optString("title","Lançamento"),r.optString("due_date"),r.optString("category_name","Sem categoria"),r.optString("wallet_name","Sem carteira"),r.optString("type"),r.optString("status"),amount);next.add(e);metadata.put(e,r);}catch(Exception ignored){}
        }
        rows=next;
        if(detail!=null){detail.dismiss();detail=null;}
        if(selected==1&&adapter!=null&&list!=null)updateList();else{int y=scroll==null?0:scroll.getScrollY();render();if(scroll!=null){ScrollView target=scroll;target.post(()->target.scrollTo(0,y));}}
    }
    private String monthLabel(){try{return LocalDate.parse(month).format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy",BR));}catch(Exception e){return "Mês sincronizado";}}
    private String money(BigDecimal n){return currency.format(n);}
    private String date(String d){try{return LocalDate.parse(d).format(DateTimeFormatter.ofPattern("dd/MM/yyyy",BR));}catch(Exception e){return d;}}
    private void navigate(int tab){
        if(tab==selected&&!goalsOpen&&!calendarOpen&&!recurringOpen&&!historyOpen&&!inboxOpen&&!adminOpen)return;
        adminOpen=false;
        inboxOpen=false;
        historyOpen=false;
        recurringOpen=false;
        calendarOpen=false;
        goalsOpen=false;
        if(detail!=null){detail.dismiss();detail=null;}
        View focus=a.getCurrentFocus();if(focus!=null){((InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(),0);focus.clearFocus();}
        selected=tab;render();if(tab==3&&available&&!busy)sync.run();
    }
    boolean goHome(){if(adminOpen){adminOpen=false;render();return true;}if(inboxOpen){inboxOpen=false;render();return true;}if(historyOpen){historyOpen=false;render();return true;}if(recurringOpen){recurringOpen=false;render();return true;}if(calendarOpen){calendarOpen=false;render();return true;}if(goalsOpen){goalsOpen=false;render();return true;}if(selected==0)return false;navigate(0);return true;}
    private void render(){
        body.removeAllViews();scroll=null;list=null;adapter=null;count=null;empty=null;
        for(int i=0;i<TABS.length;i++){boolean active=i==selected;navItems[i].setSelected(active);clickStyle(navItems[i],active?(dark?color("#263D5A"):color("#E6EEFF")):surface,14);navLabels[i].setTextColor(active?blue:muted);icons[i].setTint(active?blue:muted);}
        if(!available&&selected!=4){LinearLayout p=scrollBody();LinearLayout c=card(p,surface);label(c,"Dados indisponíveis",20,fg,true,8);label(c,"Conecte-se para validar a sessão e consultar sua família.",15,muted,false,12);control(c,"Sincronizar agora",sync,true);return;}
        adminVisible=false;
        if(adminOpen&&available&&NativeAdminPolicy.admin(accountRole)){admin(scrollBody());return;}
        if(adminOpen)adminOpen=false;
        if(inboxOpen&&available){inbox(scrollBody());return;}
        if(historyOpen&&available){history(scrollBody());return;}
        if(recurringOpen&&available){recurring(scrollBody());return;}
        if(calendarOpen&&available){calendar(scrollBody());return;}
        if(goalsOpen&&available){goals(scrollBody());return;}
        if(selected==1){transactions();return;}
        LinearLayout p=scrollBody();
        if(selected==0)home(p);else if(selected==2)wallets(p);else if(selected==3)analysis(p);else more(p);
    }
    private LinearLayout scrollBody(){scroll=new ScrollView(a);scroll.setFillViewport(true);body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));LinearLayout p=column();p.setPadding(dp(16),dp(16),dp(16),dp(16));scroll.addView(p,new ScrollView.LayoutParams(-1,-2));return p;}
    private void home(LinearLayout p){
        NativeFinance.Summary s=NativeFinance.summarize(rows);
        label(p,"Visão geral",23,fg,true,4);label(p,"Olá, "+member+" • "+monthLabel(),14,muted,false,14);
        control(p,"Calendário financeiro",this::openCalendar,false);
        LinearLayout hero=card(p,color("#1D4ED8"));label(hero,walletData==null?"Resultado do mês":"Saldo consolidado até o fim do mês",14,color("#DBEAFE"),false,6);label(hero,money(walletData==null?s.result():decimal(walletData,"consolidated")),30,Color.WHITE,true,6);label(hero,walletData==null?"Receitas recebidas menos despesas pagas":"Saldo anterior: "+money(decimal(walletData,"previous")),12,color("#DBEAFE"),false,0);
        LinearLayout pair=row();add(p,pair,12);metric(pair,"Receitas recebidas",s.income,green,true);metric(pair,"Despesas pagas",s.expense,red,false);
        paymentCenter(p);
        LinearLayout pending=card(p,surface);label(pending,"Previsão do mês",17,fg,true,8);label(pending,"A receber: "+money(s.pendingIncome),14,green,false,5);label(pending,"A pagar: "+money(s.pendingExpense),14,red,false,5);label(pending,"Resultado projetado: "+money(s.projected()),16,fg,true,0);
        NativePlanning.Result plan=NativePlanning.calculate(rows,calendarToday());
        LinearLayout planning=card(p,surface);label(planning,"Planejamento financeiro",17,fg,true,8);
        label(planning,"Despesas atrasadas: "+money(plan.overdue)+" • "+plan.overdueCount,14,red,false,5);
        label(planning,"Vencem hoje: "+money(plan.dueToday)+" • "+plan.todayCount,14,fg,false,5);
        label(planning,"Próximos 7 dias: "+money(plan.dueSoon)+" • "+plan.soonCount,14,fg,false,5);
        label(planning,"Resultado projetado: "+money(plan.projected),16,plan.projected.signum()<0?red:green,true,8);
        if(plan.projected.signum()<0)label(planning,"As despesas previstas superam as receitas do mês.",13,red,false,8);
        label(planning,"Compromissos por categoria",14,fg,true,5);
        for(java.util.Map.Entry<String,BigDecimal> item:plan.committedByCategory.entrySet())label(planning,item.getKey()+" • "+money(item.getValue()),13,muted,false,4);
        label(planning,"Somente lançamentos confirmados do mês sincronizado; não inclui operações na fila nem vencimentos de outros meses.",12,muted,false,4);
        LinearLayout chart=card(p,surface);label(chart,"Movimentação liquidada",17,fg,true,12);BigDecimal max=s.income.max(s.expense);bar(chart,"Receitas",s.income,max,green);bar(chart,"Despesas",s.expense,max,red);
        LinearLayout recent=card(p,surface);label(recent,"Últimos vencimentos do mês",17,fg,true,8);
        if(rows.isEmpty())label(recent,"Nenhum lançamento neste mês.",14,muted,false,4);
        for(int i=rows.size()-1;i>=Math.max(0,rows.size()-4);i--)add(recent,entryView(rows.get(i)),5);
        control(recent,"Ver todos os lançamentos",()->navigate(1),false);
        if(walletData!=null){LinearLayout balances=card(p,surface);label(balances,"Saldos por carteira",17,fg,true,8);renderBalances(balances);control(balances,"Ver carteiras",()->navigate(2),false);}
        label(p,"Totais confirmados pelo servidor; operações na fila ainda não entram nos valores.",12,muted,false,0);
    }
    private void paymentCenter(LinearLayout p){
        NativeFinance.Payments m=NativeFinance.payments(rows);
        LinearLayout c=card(p,surface);
        label(c,"Central de pagamentos",17,fg,true,5);
        label(c,monthLabel()+" • despesas por vencimento",13,muted,false,12);
        label(c,"Já pago • "+m.paid.size()+" lançamento(s)",14,fg,false,3);
        label(c,money(m.paidAmount),22,green,true,10);
        label(c,"Falta pagar • "+m.pending.size()+" lançamento(s)",14,fg,false,3);
        label(c,money(m.pendingAmount),22,red,true,10);
        if(m.total.signum()>0)bar(c,"Quitado por valor: "+m.percent()+"%",m.paidAmount,m.total,green);
        else label(c,"Sem compromissos a liquidar no mês.",14,muted,false,8);
        label(c,m.total.signum()>0?money(m.paidAmount)+" pagos de "+money(m.total):"Total de compromissos: "+money(m.total),13,fg,false,12);
        control(c,"Ver contas pagas ("+m.paid.size()+")",()->{query="";filter=5;navigate(1);},false);
        control(c,"Ver contas pendentes ("+m.pending.size()+")",()->{query="";filter=6;navigate(1);},false);
        label(c,"Vencimentos do mês sincronizado, não datas efetivas de pagamento. Operações na fila não entram nos totais.",12,muted,false,4);
    }
    private void metric(LinearLayout parent,String name,BigDecimal value,int tint,boolean first){
        LinearLayout c=column();c.setBackground(shape(surface,16,true));pad(c,12);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(first)lp.rightMargin=dp(8);parent.addView(c,lp);label(c,name,12,muted,false,6);label(c,money(value),18,tint,true,0);
    }
    private void bar(LinearLayout p,String name,BigDecimal amount,BigDecimal max,int tint){
        label(p,name+"  •  "+money(amount),13,fg,false,5);ProgressBar b=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);b.setMax(1000);b.setProgress(max.signum()<=0?0:Math.max(0,Math.min(1000,amount.multiply(BigDecimal.valueOf(1000)).divide(max,0,java.math.RoundingMode.HALF_UP).intValue())));b.setProgressTintList(ColorStateList.valueOf(tint));b.setProgressBackgroundTintList(ColorStateList.valueOf(line));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(10));lp.bottomMargin=dp(12);p.addView(b,lp);
    }
    private View entryView(NativeFinance.Entry e){
        LinearLayout c=column();c.setPadding(dp(12),dp(10),dp(12),dp(10));clickStyle(c,surface,12);c.setFocusable(true);c.setOnClickListener(v->showEntry(e));
        label(c,e.title,16,fg,true,3);
        label(c,(e.income()?"+ ":e.expense()?"− ":"")+money(e.amount),16,e.income()?green:e.expense()?red:fg,true,3);
        label(c,date(e.date)+" • "+e.category+" • "+(e.paid()?"Liquidado":e.pending()?"Pendente":"Outro status"),12,muted,false,0);JSONObject row=metadata.get(e);if(row!=null&&NativeMutation.pending(outbox,row.optString("id")))label(c,"Alteração na fila",12,blue,true,0);return c;
    }
    private void showEntry(NativeFinance.Entry e){
        if(!available)return;
        JSONObject row=metadata.get(e);boolean pending=row!=null&&NativeMutation.pending(outbox,row.optString("id"));
        boolean edit=!pending&&identity!=null&&NativeMutation.allowed(identity,row,"edit");
        boolean delete=!pending&&identity!=null&&NativeMutation.allowed(identity,row,"delete");
        String author=row==null?"":row.optString("created_by_name","");
        AlertDialog.Builder b=new AlertDialog.Builder(a,dialogTheme()).setTitle(e.title)
            .setMessage("Valor: "+money(e.amount)+"\nTipo: "+(e.income()?"Receita":"Despesa")+"\nVencimento: "+date(e.date)+"\nCategoria: "+e.category+"\nCarteira: "+e.wallet+"\nSituação: "+(e.paid()?"Liquidado":e.pending()?"Pendente":"Outro status")+"\nAutor: "+author+(pending?"\nOperação na fila. Confira a sincronização.":(!edit&&!delete?"\nEdição/exclusão indisponíveis neste lançamento.":"")))
            .setPositiveButton("Fechar",null);
        if(edit)b.setNeutralButton("Editar",(d,w)->openEntry(row));
        if(delete)b.setNegativeButton("Excluir",(d,w)->confirmDelete(row));
        if(!pending&&identity!=null&&row!=null&&e.expense()&&e.pending()&&row.has("card_reference_date")&&row.isNull("card_reference_date")&&row.has("card_id")&&row.isNull("card_id")&&!row.isNull("edit_revision"))b.setPositiveButton("Registrar pagamento",(d,w)->expensePaymentForm(row,e.amount));
        detail=b.create();detail.show();
    }
    private void confirmDelete(JSONObject row){
        if(!available||busy||identity==null||!NativeMutation.allowed(identity,row,"delete"))return;
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Excluir lançamento?")
            .setMessage(row.optString("title")+"\nA exclusão será enviada à família quando houver conexão. Se o registro tiver mudado, não será excluído.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Confirmar exclusão",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            mutationSaver.save(row.optString("id"),row.optLong("edit_revision",-1),"delete",null,result->{
                if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Exclusão registrada na fila.",Toast.LENGTH_SHORT).show();}
                else{dialog.setMessage(result);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);dialog.setCancelable(true);}
            });
        });
    }
    private void transactions(){
        LinearLayout controls=column();controls.setPadding(dp(16),dp(12),dp(16),dp(4));add(body,controls,0);
        label(controls,"Lançamentos",23,fg,true,6);control(controls,"+ Novo lançamento",this::chooseEntry,true);control(controls,"Pesquisar histórico completo",this::openHistory,false);
        EditText search=new EditText(a);search.setSingleLine(true);search.setInputType(InputType.TYPE_CLASS_TEXT);search.setHint("Buscar título, categoria ou carteira");search.setTextSize(15);search.setTextColor(fg);search.setHintTextColor(muted);search.setText(query);search.setBackground(shape(surface,12,true));pad(search,12);search.setSaveEnabled(false);add(controls,search,8);
        Spinner spinner=new Spinner(a);spinner.setContentDescription("Filtrar lançamentos");spinner.setBackground(shape(surface,12,true));spinner.setMinimumHeight(dp(48));ArrayAdapter<String> filters=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,FILTERS){
            @Override public View getView(int pos,View v,android.view.ViewGroup p){TextView t=(TextView)super.getView(pos,v,p);t.setTextColor(fg);t.setPadding(dp(12),dp(8),dp(12),dp(8));return t;}
            @Override public View getDropDownView(int pos,View v,android.view.ViewGroup p){TextView t=(TextView)super.getDropDownView(pos,v,p);t.setTextColor(fg);t.setBackgroundColor(surface);return t;}
        };filters.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(filters);spinner.setSelection(filter);add(controls,spinner,5);
        count=label(controls,"",13,muted,false,4);
        empty=text("Nenhum lançamento encontrado.",15,muted,false);empty.setGravity(Gravity.CENTER);pad(empty,20);add(body,empty,0);
        list=new ListView(a);list.setDivider(new android.graphics.drawable.ColorDrawable(line));list.setDividerHeight(dp(1));list.setPadding(dp(16),0,dp(16),dp(12));list.setClipToPadding(false);body.addView(list,new LinearLayout.LayoutParams(-1,0,1));adapter=new EntryAdapter();list.setAdapter(adapter);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int after){}public void onTextChanged(CharSequence s,int st,int before,int c){query=s.toString();updateList();}public void afterTextChanged(Editable e){}});
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> parent,View v,int pos,long id){if(filter!=pos){filter=pos;updateList();}}public void onNothingSelected(AdapterView<?> p){}});
        controls.setFocusableInTouchMode(true);controls.requestFocus();updateList();
    }
    private void updateList(){
        if(adapter==null||list==null)return;int first=list.getFirstVisiblePosition();View top=list.getChildAt(0);int offset=top==null?0:top.getTop();adapter.items=NativeFinance.filter(rows,query,filter);adapter.notifyDataSetChanged();count.setText(adapter.items.size()+" de "+rows.size()+" lançamentos • "+monthLabel());empty.setVisibility(adapter.items.isEmpty()?View.VISIBLE:View.GONE);list.setVisibility(adapter.items.isEmpty()?View.GONE:View.VISIBLE);if(!adapter.items.isEmpty())list.setSelectionFromTop(Math.min(first,adapter.items.size()-1),offset);
    }
    private final class EntryAdapter extends BaseAdapter{
        List<NativeFinance.Entry> items=new ArrayList<>();public int getCount(){return items.size();}public Object getItem(int p){return items.get(p);}public long getItemId(int p){return p;}public View getView(int p,View old,android.view.ViewGroup parent){return entryView(items.get(p));}
    }
    boolean intelligenceRequested(){return available&&selected==3;}
    private String monthText(String value){try{return java.time.YearMonth.parse(value).format(DateTimeFormatter.ofPattern("MMM yyyy",BR));}catch(Exception e){return value;}}
    private BigDecimal balance(JSONObject m){return decimal(m,"income").subtract(decimal(m,"expense"));}
    private void intelligence(LinearLayout p,NativeFinance.Summary s){
        LinearLayout health=card(p,surface);label(health,"Saúde financeira • mês atual",17,fg,true,8);
        BigDecimal rate=s.income.signum()==0?null:NativeIntelligence.utilization(s.result(),s.income);
        label(health,"Taxa de economia: "+(rate==null?"Indisponível (sem receitas recebidas)":rate.toPlainString().replace('.',',')+"%"),15,rate!=null&&rate.signum()<0?red:fg,true,5);
        label(health,"Resultado: "+money(s.result()),14,s.result().signum()<0?red:green,false,5);
        label(health,"Resultado projetado: "+money(s.projected()),14,s.projected().signum()<0?red:fg,false,5);
        if(s.projected().signum()<0)label(health,"Atenção: projeção negativa caso todas as pendências sejam liquidadas.",13,red,false,8);
        JSONObject intel=identity==null?null:identity.optJSONObject("intelligence");
        control(health,"Atualizar inteligência financeira",sync,false);
        if(intel==null||!month.equals(intel.optString("month"))){label(health,"Histórico, orçamentos e análise familiar ainda não consultados. Conecte-se e sincronize.",13,muted,false,8);return;}
        label(health,"Histórico consultado: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,BR).format(new Date(intel.optLong("loaded"))),12,muted,false,8);
        renderEvolution(p,intel.optJSONObject("evolution"));
        JSONArray series=intel.optJSONArray("series");
        LinearLayout history=card(p,surface);label(history,"Evolução financeira • 12 meses",17,fg,true,8);
        BigDecimal max=BigDecimal.ONE,cumulative=BigDecimal.ZERO,yearIncome=BigDecimal.ZERO,yearExpense=BigDecimal.ZERO;int coverage=0;
        for(int i=0;i<12;i++){JSONObject m=series.optJSONObject(i);max=max.max(decimal(m,"income")).max(decimal(m,"expense"));yearIncome=yearIncome.add(decimal(m,"income"));yearExpense=yearExpense.add(decimal(m,"expense"));if(m.optInt("paid_count")>0)coverage++;}
        label(history,"Receitas: "+money(yearIncome)+" • Despesas: "+money(yearExpense),13,fg,false,5);
        label(history,coverage+"/12 meses com lançamentos liquidados. O mês atual ainda está em andamento.",12,muted,false,8);
        JSONObject previous=series.optJSONObject(10),before=series.optJSONObject(9);
        if(previous.optInt("paid_count")>0&&before.optInt("paid_count")>0&&decimal(before,"expense").signum()>0){
            BigDecimal change=NativeIntelligence.utilization(decimal(previous,"expense").subtract(decimal(before,"expense")),decimal(before,"expense"));
            label(history,"Despesas pagas • "+monthText(previous.optString("month"))+" versus "+monthText(before.optString("month"))+": "+(change.signum()>0?"+":"")+change.toPlainString().replace('.',',')+"%",13,change.signum()>0?red:fg,true,8);
        }else label(history,"Comparativo entre meses encerrados indisponível: base anterior sem despesas ou registros liquidados.",12,muted,false,8);
        for(int i=0;i<12;i++){JSONObject m=series.optJSONObject(i);cumulative=cumulative.add(balance(m));label(history,monthText(m.optString("month")),14,fg,true,5);
            if(m.optInt("count")==0){label(history,"Sem lançamentos registrados",12,muted,false,7);continue;}
            bar(history,"Receitas",decimal(m,"income"),max,green);bar(history,"Despesas",decimal(m,"expense"),max,red);
            label(history,"Resultado acumulado no período: "+money(cumulative),12,muted,false,7);}
        label(history,"Resultado acumulado não equivale a patrimônio líquido nem saldo bancário.",12,muted,false,8);
        LinearLayout forecast=card(p,surface);label(forecast,"Projeções • próximos 3 meses",17,fg,true,8);
        for(int i=12;i<15;i++){JSONObject m=series.optJSONObject(i);label(forecast,monthText(m.optString("month")),14,fg,true,5);
            if(m.optInt("count")==0){label(forecast,"Sem lançamentos previstos registrados",12,muted,false,8);continue;}
            BigDecimal projected=balance(m).add(decimal(m,"pending_income")).subtract(decimal(m,"pending_expense"));
            label(forecast,"A receber: "+money(decimal(m,"pending_income"))+" • A pagar: "+money(decimal(m,"pending_expense")),13,muted,false,4);
            label(forecast,"Resultado previsto: "+money(projected),14,projected.signum()<0?red:green,true,8);}
        label(forecast,"Somente lançamentos registrados. Não é uma previsão garantida de saldo.",12,muted,false,5);
        LinearLayout budget=card(p,surface);label(budget,"Orçamentos por categoria",17,fg,true,8);
        Map<String,BigDecimal> spent=new HashMap<>();for(NativeFinance.Entry e:rows)if(e.expense()&&e.paid())spent.merge(NativeIntelligence.categoryKey(e.category),e.amount,BigDecimal::add);
        JSONArray budgets=intel.optJSONArray("budgets");
        if(!intel.optBoolean("budgets_available"))label(budget,"Orçamentos indisponíveis nesta consulta.",13,muted,false,8);
        else if(budgets.length()==0)label(budget,"Nenhum orçamento cadastrado.",13,muted,false,8);
        else for(int i=0;i<budgets.length();i++){JSONObject b=budgets.optJSONObject(i);String name=b.optString("category_name");BigDecimal limit=decimal(b,"monthly_limit"),paid=spent.getOrDefault(NativeIntelligence.categoryKey(name),BigDecimal.ZERO);
            BigDecimal used=NativeIntelligence.utilization(paid,limit);label(budget,name+" • "+used.toPlainString().replace('.',',')+"%",14,fg,true,4);
            bar(budget,"Pago / limite "+money(limit),paid,limit,paid.compareTo(limit)>0?red:blue);
            label(budget,(paid.compareTo(limit)>0?"Excedido: ":"Restante: ")+money(limit.subtract(paid).abs()),13,paid.compareTo(limit)>0?red:muted,false,8);
            if("admin".equals(accountRole)){control(budget,"Editar limite • "+name,()->openBudget(b,false),false);control(budget,"Excluir orçamento • "+name,()->openBudget(b,true),false);}}
        if(intel.optBoolean("budgets_available")&&"admin".equals(accountRole))control(budget,"+ Novo orçamento",()->openBudget(null,false),true);
        label(budget,"Limites atuais da família. Somente administradores podem alterar; exige internet.",12,muted,false,8);
        LinearLayout family=card(p,surface);label(family,"Comparativo familiar • mês atual",17,fg,true,8);
        JSONArray people=intel.optJSONArray("family");
        if(!intel.optBoolean("family_available"))label(family,"Análise familiar indisponível nesta consulta.",13,muted,false,8);
        else if(people.length()==0)label(family,"Nenhum integrante ou lançamento encontrado.",13,muted,false,8);
        else for(int i=0;i<people.length();i++){JSONObject f=people.optJSONObject(i);BigDecimal income=decimal(f,"paid_income"),expense=decimal(f,"paid_expense");
            label(family,f.optString("label","Integrante")+(identity.optString("user").equals(f.optString("author_id"))?" (você)":""),15,fg,true,5);
            label(family,"Recebido: "+money(income)+" • Pago: "+money(expense),13,fg,false,4);
            label(family,"A receber: "+money(decimal(f,"pending_income"))+" • A pagar: "+money(decimal(f,"pending_expense")),13,muted,false,4);
            label(family,"Resultado: "+money(income.subtract(expense))+" • "+f.optLong("count")+" lançamento(s)",13,muted,false,8);}
        label(family,"Distribuição por autor do lançamento; não representa necessariamente quem consumiu ou pagou.",12,muted,false,5);
    }
    private void renderEvolution(LinearLayout p,JSONObject evolution){
        LinearLayout c=card(p,surface);label(c,"Evolução do saldo financeiro",17,fg,true,8);
        if(evolution==null){label(c,"Consulta indisponível. Sincronize após instalar a migração 039. Nenhum saldo foi presumido.",13,muted,false,8);return;}
        JSONArray points=evolution.optJSONArray("points");JSONObject current=points.optJSONObject(11);
        BigDecimal paid=decimal(current,"paid_balance"),pendingIncome=decimal(current,"pending_income"),pendingExpense=decimal(current,"pending_expense");
        BigDecimal projected=NativeIntelligence.projectedBalance(paid,pendingIncome,pendingExpense);
        label(c,"Saldo anterior ao período de 12 meses: "+money(decimal(evolution,"opening_balance")),13,muted,false,5);
        label(c,"Saldo liquidado acumulado: "+money(paid),19,paid.signum()<0?red:green,true,5);
        label(c,"Pendências acumuladas a receber: "+money(pendingIncome),14,fg,false,4);
        label(c,"Pendências acumuladas a pagar: "+money(pendingExpense),14,red,false,4);
        label(c,"Saldo projetado até o fim do mês: "+money(projected),17,projected.signum()<0?red:green,true,8);
        label(c,"Pendências de meses anteriores: a receber "+money(decimal(evolution,"prior_pending_income"))+" • a pagar "+money(decimal(evolution,"prior_pending_expense")),12,muted,false,8);
        if(projected.signum()<0)label(c,"Atenção: os compromissos registrados superam o saldo e as receitas previstas.",13,red,true,8);
        label(c,"Histórico de 12 meses • saldos no fechamento por vencimento",15,fg,true,6);
        BigDecimal max=BigDecimal.ONE;
        for(int i=0;i<12;i++)max=max.max(decimal(points.optJSONObject(i),"paid_balance").abs());
        for(int i=0;i<12;i++){
            JSONObject item=points.optJSONObject(i);BigDecimal value=decimal(item,"paid_balance");String name=monthText(item.optString("month").substring(0,7));
            if(item.optLong("paid_count")==0){label(c,name+" • sem registros liquidados até o período",12,muted,false,5);continue;}
            label(c,name+" • "+money(value),13,value.signum()<0?red:fg,true,3);
            bar(c,value.signum()<0?"Saldo negativo (magnitude)":"Saldo positivo (magnitude)",value.abs(),max,value.signum()<0?red:green);
        }
        label(c,"Projeção acumulada • próximos 3 meses",15,fg,true,6);
        for(int i=12;i<15;i++){
            JSONObject item=points.optJSONObject(i);BigDecimal future=NativeIntelligence.projectedBalance(decimal(item,"paid_balance"),decimal(item,"pending_income"),decimal(item,"pending_expense"));
            label(c,monthText(item.optString("month").substring(0,7))+" • "+money(future),14,future.signum()<0?red:green,true,6);
        }
        label(c,"Cada projeção inclui o saldo anterior e todas as pendências até o fim do mês indicado, sem somar novamente as transferências internas. Base: registros atuais por vencimento, inclusive ajustes retroativos. Não é patrimônio líquido, saldo bancário real ou garantia de recebimento.",12,muted,false,8);
    }
    private void openBudget(JSONObject b,boolean remove){
        if(!available||busy||editing()||!"admin".equals(accountRole))return;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        EditText category=entryField(form,"Categoria",InputType.TYPE_CLASS_TEXT,100);
        EditText amount=entryField(form,"Limite mensal (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);
        if(b!=null){category.setText(b.optString("category_name"));category.setEnabled(false);amount.setText(b.optString("monthly_limit"));}
        if(remove){amount.setEnabled(false);label(form,"Remover o orçamento não exclui os lançamentos financeiros.",14,muted,false,8);}
        TextView error=label(form,"",13,red,true,4);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle(remove?"Excluir orçamento":b==null?"Novo orçamento":"Editar orçamento").setView(view).setNegativeButton("Cancelar",null).setPositiveButton(remove?"Excluir":"Salvar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONObject payload;
            try{
                String name=category.getText().toString().trim();if(name.isEmpty()||name.length()>100)throw new IllegalArgumentException("Informe uma categoria válida.");
                payload=new JSONObject().put("p_action",remove?"delete":b==null?"create":"edit").put("p_id",b==null?JSONObject.NULL:b.getString("id"))
                    .put("p_category",name).put("p_limit",remove?JSONObject.NULL:NativeWalletPolicy.amount(amount.getText().toString()).toPlainString())
                    .put("p_expected",b==null?JSONObject.NULL:b.getString("monthly_limit"));
            }catch(Exception ex){error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Confira os dados.");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            budgetSaver.save(payload,result->{if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Orçamento confirmado no servidor.",Toast.LENGTH_SHORT).show();}
                else{dialog.dismiss();new AlertDialog.Builder(a,dialogTheme()).setTitle("Orçamento").setMessage(result).setPositiveButton("OK",null).show();}});
        });
    }
    private void analysis(LinearLayout p){
        label(p,"Análises",23,fg,true,5);label(p,"Despesas pagas e movimentação por carteira",14,muted,false,14);
        NativeFinance.Summary s=NativeFinance.summarize(rows);intelligence(p,s);LinearLayout c=card(p,surface);label(c,"Despesas pagas por categoria",17,fg,true,10);
        List<Map.Entry<String,BigDecimal>> categories=new ArrayList<>(NativeFinance.categories(rows).entrySet());categories.sort((x,y)->y.getValue().compareTo(x.getValue()));
        if(categories.isEmpty())label(c,"Sem despesas pagas no período.",14,muted,false,0);for(Map.Entry<String,BigDecimal> e:categories)bar(c,e.getKey(),e.getValue(),s.expense,red);
        label(p,"Movimentação por carteira",18,fg,true,8);
        Map<String,NativeFinance.Summary> wallets=NativeFinance.wallets(rows);
        if(wallets.isEmpty())label(p,"Nenhuma movimentação neste mês.",14,muted,false,8);
        for(Map.Entry<String,NativeFinance.Summary> e:wallets.entrySet()){LinearLayout w=card(p,surface);NativeFinance.Summary v=e.getValue();label(w,e.getKey(),16,fg,true,6);label(w,"Recebido: "+money(v.income),14,green,false,4);label(w,"Pago: "+money(v.expense),14,red,false,4);label(w,"Despesas pendentes: "+money(v.pendingExpense),13,muted,false,0);}
        label(p,"Os valores representam lançamentos do mês, não o saldo disponível ou limite dos cartões.",12,muted,false,0);
    }
    private BigDecimal decimal(JSONObject o,String name){return new BigDecimal(o.optString(name));}
    private void renderBalances(LinearLayout p){
        JSONObject balances=walletData.optJSONObject("balances");if(balances==null)return;
        for(String name:new String[]{"Conta Principal","Vale Alimentação","Cartão de Crédito","Reserva","Caixinhas"}){
            BigDecimal amount=decimal(balances,name);label(p,name+" • "+money(amount),16,amount.signum()<0?red:fg,true,8);
        }
    }
    private boolean reversalQueued(String id){
        for(int i=0;i<outbox.length();i++){JSONObject item=outbox.optJSONObject(i);if(item==null||!"reverse".equals(item.optString("kind")))continue;JSONObject x=item.optJSONObject("payload");if(x!=null&&id.equals(x.optString("p_id")))return true;}return false;
    }
    private void wallets(LinearLayout p){
        label(p,"Carteiras",23,fg,true,8);
        if(walletData==null){label(p,"Sincronize após instalar a Fase 34 para carregar os saldos.",14,muted,false,12);control(p,"Sincronizar agora",sync,true);return;}
        label(p,"Saldos acumulados até o fim de "+monthLabel(),13,muted,false,12);
        LinearLayout summary=card(p,color("#1D4ED8"));label(summary,"Saldo consolidado",14,color("#DBEAFE"),false,6);label(summary,money(decimal(walletData,"consolidated")),28,Color.WHITE,true,4);label(summary,"Saldo anterior: "+money(decimal(walletData,"previous")),13,color("#DBEAFE"),false,0);
        LinearLayout balances=card(p,surface);label(balances,"Saldos por carteira",17,fg,true,8);renderBalances(balances);
        JSONObject b=walletData.optJSONObject("balances");if(b!=null)label(balances,"Conta Principal + Reserva (fora das caixinhas): "+money(decimal(b,"Conta Principal").add(decimal(b,"Reserva"))),13,muted,false,8);
        control(balances,"Transferir entre carteiras",this::openTransfer,true);
        control(p,"Caixinhas e metas",this::openGoals,true);
        renderCards(p);
        renderInvoices(p);
        label(p,"Movimentações internas",18,fg,true,8);JSONArray moves=walletData.optJSONArray("movements");
        if(moves==null||moves.length()==0)label(p,"Nenhuma movimentação neste mês.",14,muted,false,8);
        if(moves!=null)for(int i=0;i<moves.length();i++){
            JSONObject m=moves.optJSONObject(i);if(m==null)continue;LinearLayout item=card(p,surface);String kind=m.optString("kind");
            label(item,("invoice_payment".equals(kind)?"Pagamento de fatura":"reversal".equals(kind)?"Estorno":"Transferência")+" • "+money(decimal(m,"amount")),16,fg,true,5);
            label(item,date(m.optString("movement_date"))+" • "+m.optString("source_wallet")+" → "+m.optString("destination_wallet"),13,muted,false,6);
            if(m.optBoolean("reversed"))label(item,"Estornada",13,muted,true,0);
            else if(reversalQueued(m.optString("id")))label(item,"Estorno aguardando sincronização",13,blue,true,0);
            else if(NativeWalletPolicy.reverse(accountRole,kind,false))control(item,"Estornar transferência",()->confirmReverse(m),false);
        }
        if(moves!=null&&walletData.optLong("movement_count")>moves.length())label(p,"Exibindo os 300 movimentos mais recentes.",12,muted,false,8);
        label(p,"Os valores refletem lançamentos liquidados e movimentos confirmados, não o saldo bancário em tempo real. Limites estimados a partir dos registros. Pagamentos registrados pelo aplicativo não realizam transferência bancária.",12,muted,false,0);
    }
    private boolean cardQueued(String id){
        for(int i=0;i<outbox.length();i++){JSONObject item=outbox.optJSONObject(i);if(item==null||!"card".equals(item.optString("kind")))continue;JSONObject x=item.optJSONObject("payload");if(x!=null&&id.equals(x.optString("p_id")))return true;}return false;
    }
    private void renderCards(LinearLayout p){
        label(p,"Cartões de crédito",18,fg,true,8);
        if(cardData==null){label(p,"Sincronize após instalar a Fase 35 para consultar os cartões.",13,muted,false,12);return;}
        JSONArray cards=cardData.optJSONArray("cards");JSONObject overview=cardData.optJSONObject("overview");JSONArray metrics=overview.optJSONArray("cards");
        if("admin".equals(accountRole))control(p,"+ Cadastrar cartão",()->openCard(null),true);
        if(cards.length()==0)label(p,"Nenhum cartão cadastrado.",14,muted,false,8);
        BigDecimal usedTotal=BigDecimal.ZERO,limits=BigDecimal.ZERO,knownUsed=BigDecimal.ZERO;int known=0;
        Map<String,JSONObject> byId=new HashMap<>();
        for(int i=0;i<metrics.length();i++){JSONObject c=metrics.optJSONObject(i);byId.put(c.optString("id"),c);}
        for(int i=0;i<cards.length();i++){
            JSONObject c=cards.optJSONObject(i),v=byId.get(c.optString("id"));if(v==null)continue;
            BigDecimal used=decimal(v,"used");BigDecimal limit=c.isNull("credit_limit")?null:decimal(c,"credit_limit");usedTotal=usedTotal.add(used);if(limit!=null){known++;limits=limits.add(limit);knownUsed=knownUsed.add(used);}
            LinearLayout item=card(p,surface);label(item,c.optString("bank_name")+" · "+c.optString("card_name"),17,fg,true,5);
            label(item,"Fechamento: "+(c.isNull("closing_day")?"—":c.optString("closing_day"))+" • Vencimento: "+(c.isNull("due_day")?"—":c.optString("due_day"))+" • "+(c.optBoolean("active")?"Ativo":"Inativo"),13,muted,false,8);
            label(item,"Limite utilizado: "+money(used),16,fg,true,5);
            if(limit!=null){
                BigDecimal available=limit.subtract(used),pct=NativeCardPolicy.percent(used,limit);int alert=c.optInt("alert_percent",80);String state=NativeCardPolicy.status(used,limit,alert);
                label(item,"Limite cadastrado: "+money(limit),14,fg,false,4);label(item,"Disponível estimado: "+money(available),16,available.signum()<0?red:green,true,5);
                bar(item,"Utilização "+pct.toPlainString().replace('.',',')+"%",used,limit,"Dentro do limite".equals(state)?blue:red);
                label(item,state+" • Alerta em "+alert+"%",13,"Dentro do limite".equals(state)?muted:red,true,8);
            }else label(item,"Limite não informado",13,muted,false,8);
            label(item,"Em atraso: "+money(decimal(v,"overdue")),14,fg,false,4);label(item,"Até o fim do mês (não vencidas): "+money(decimal(v,"current_due")),14,fg,false,4);label(item,"Meses futuros: "+money(decimal(v,"future")),14,fg,false,4);
            if(decimal(v,"undated").signum()>0)label(item,"Sem vencimento: "+money(decimal(v,"undated")),13,muted,false,4);
            if(decimal(v,"after_horizon").signum()>0)label(item,"Após seis meses seguintes: "+money(decimal(v,"after_horizon")),13,muted,false,4);
            label(item,v.optInt("pending_count")+" compra(s)/parcela(s) pendente(s)",13,muted,false,5);
            control(item,"Histórico e próximas faturas",()->showCardHistory(v,overview.optString("month")),false);
            if(cardQueued(c.optString("id")))label(item,"Configuração aguardando sincronização",13,blue,true,0);
            else if("admin".equals(accountRole))control(item,"Editar cartão",()->openCard(c),false);
        }
        LinearLayout summary=card(p,surface);label(summary,"Resumo dos cartões",17,fg,true,6);label(summary,"Compromissos: "+money(usedTotal),15,fg,true,5);
        label(summary,"Limites informados: "+(known==0?"Não informado":money(limits)),14,fg,false,4);label(summary,"Disponível nos cartões com limite: "+(known==0?"Não informado":money(limits.subtract(knownUsed))),14,fg,false,4);
        if(known<cards.length())label(summary,"Disponível consolidado parcial: "+(cards.length()-known)+" cartão(ões) sem limite.",13,muted,false,4);
        BigDecimal legacy=decimal(overview,"unassigned_pending");if(legacy.signum()>0)label(summary,"Compras antigas sem cartão vinculado: "+money(legacy)+" (fora dos limites individuais).",13,muted,false,4);
        label(summary,"Posição dos registros: "+date(overview.optString("today"))+" • Não representa consulta ao banco.",12,muted,false,0);
    }
    private void showCardHistory(JSONObject v,String month){
        if(!available)return;ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        label(p,"Valores por vencimento e situação atual, não histórico do limite bancário.",13,muted,false,12);
        JSONArray history=v.optJSONArray("months");Map<String,JSONObject> byMonth=new HashMap<>();if(history!=null)for(int i=0;i<history.length();i++){JSONObject r=history.optJSONObject(i);if(r!=null)byMonth.put(r.optString("month"),r);}
        try{java.time.YearMonth start=java.time.YearMonth.parse(month).minusMonths(5);for(int i=0;i<12;i++){String key=start.plusMonths(i).toString();JSONObject r=byMonth.get(key);BigDecimal paid=r==null?BigDecimal.ZERO:decimal(r,"paid"),pending=r==null?BigDecimal.ZERO:decimal(r,"pending");LinearLayout item=card(p,surface);label(item,key,15,fg,true,4);label(item,"Pago: "+money(paid)+" • Pendente: "+money(pending),13,fg,false,3);label(item,"Total: "+money(paid.add(pending)),14,fg,true,0);}}catch(Exception ex){label(p,"Histórico indisponível. Sincronize novamente.",14,muted,false,4);}
        detail=new AlertDialog.Builder(a,dialogTheme()).setTitle(v.optString("bank_name")+" · "+v.optString("card_name")).setView(s).setPositiveButton("Fechar",null).create();detail.show();
    }
    private void openCard(JSONObject existing){
        if(!available||busy||editing()||cardData==null||!"admin".equals(accountRole))return;
        ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        EditText bank=entryField(p,"Banco",InputType.TYPE_CLASS_TEXT,80),name=entryField(p,"Nome do cartão",InputType.TYPE_CLASS_TEXT,80);
        EditText close=entryField(p,"Dia de fechamento",InputType.TYPE_CLASS_NUMBER,2),due=entryField(p,"Dia de vencimento",InputType.TYPE_CLASS_NUMBER,2);
        EditText limit=entryField(p,"Limite (R$, opcional)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14),alert=entryField(p,"Alerta de utilização (%)",InputType.TYPE_CLASS_NUMBER,3);
        CheckBox active=new CheckBox(a);active.setText("Cartão ativo");active.setTextColor(fg);active.setChecked(true);add(p,active,8);alert.setText("80");
        String id=existing==null?UUID.randomUUID().toString():existing.optString("id");
        if(existing!=null){bank.setText(existing.optString("bank_name"));name.setText(existing.optString("card_name"));close.setText(existing.isNull("closing_day")?"":existing.optString("closing_day"));due.setText(existing.isNull("due_day")?"":existing.optString("due_day"));limit.setText(existing.isNull("credit_limit")?"":existing.optString("credit_limit"));alert.setText(existing.optString("alert_percent","80"));active.setChecked(existing.optBoolean("active"));}
        TextView error=label(p,"",13,red,true,4);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle(existing==null?"Cadastrar cartão":"Editar cartão").setView(s).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",null).create();entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONObject payload;try{payload=new JSONObject().put("p_id",id).put("p_revision",existing==null?JSONObject.NULL:existing.getLong("revision")).put("p_bank",NativeCardPolicy.name(bank.getText().toString())).put("p_name",NativeCardPolicy.name(name.getText().toString())).put("p_close",NativeCardPolicy.number(close.getText().toString(),31)).put("p_due",NativeCardPolicy.number(due.getText().toString(),31)).put("p_limit",limit.getText().toString()).put("p_alert",NativeCardPolicy.number(alert.getText().toString(),100)).put("p_active",active.isChecked());NativeCardPolicy.limit(limit.getText().toString());}catch(Exception ex){error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Confira os dados.");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            cardSaver.save(payload,result->{if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Cartão registrado na fila.",Toast.LENGTH_SHORT).show();}else{error.setText(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
        });
    }
    private void chooseEntry(){
        if(!available||busy||editing())return;
        new AlertDialog.Builder(a,dialogTheme()).setTitle("Novo lançamento").setItems(new String[]{"Receita ou despesa avulsa","Compra no cartão (à vista ou parcelada)"},(d,w)->{if(w==0)openEntry();else openPurchase();}).show();
    }
    private boolean invoicesReady(){return invoiceData!=null&&!invoiceData.optBoolean("overflow")&&cardData!=null;}
    private String cardLabel(String id){
        JSONArray cards=cardData==null?null:cardData.optJSONArray("cards");
        if(cards!=null)for(int i=0;i<cards.length();i++){JSONObject c=cards.optJSONObject(i);if(c!=null&&id.equals(c.optString("id")))return c.optString("bank_name")+" · "+c.optString("card_name");}
        return "Cartão";
    }
    private void renderInvoices(LinearLayout p){
        label(p,"Faturas e pagamentos",18,fg,true,8);
        if(!invoicesReady()){label(p,invoiceData!=null&&invoiceData.optBoolean("overflow")?"Quantidade de registros excede o limite local. Consulte a web.":"Sincronize após instalar a Fase 36.",14,muted,false,8);return;}
        label(p,"Pendências de todos os meses e liquidações dos últimos cinco meses até os seis seguintes.",12,muted,false,8);
        JSONArray rows=invoiceData.optJSONArray("rows");Map<String,List<JSONObject>> bills=new TreeMap<>();
        for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);String k=r.optString("due_date")+"|"+r.optString("card_id");bills.computeIfAbsent(k,x->new ArrayList<>()).add(r);}
        if(bills.isEmpty())label(p,"Nenhuma fatura encontrada.",14,muted,false,8);
        for(Map.Entry<String,List<JSONObject>> bill:bills.entrySet()){
            List<JSONObject> entries=bill.getValue();JSONObject first=entries.get(0);String id=first.optString("card_id"),due=first.optString("due_date");
            BigDecimal total=BigDecimal.ZERO,pending=BigDecimal.ZERO;JSONArray ids=new JSONArray();
            for(JSONObject r:entries){BigDecimal v=decimal(r,"amount");total=total.add(v);if("pending".equals(r.optString("status"))){pending=pending.add(v);ids.put(r.optString("id"));}}
            LinearLayout item=card(p,surface);label(item,cardLabel(id),16,fg,true,4);label(item,"Vencimento: "+date(due),13,muted,false,4);label(item,"Total exibido: "+money(total),15,fg,true,4);label(item,ids.length()==0?"Liquidada":"Pendente: "+money(pending),14,ids.length()==0?green:red,true,6);
            control(item,"Ver lançamentos da fatura",()->showInvoiceItems(id,due,entries),false);
            final BigDecimal payAmount=pending;
            if(ids.length()>0)control(item,"Registrar pagamento",()->openPayment(id,due,ids,payAmount),true);
        }
    }
    private void showInvoiceItems(String id,String due,List<JSONObject> entries){
        if(!available)return;ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        for(JSONObject r:entries){LinearLayout item=card(p,surface);label(item,r.optString("title")+" • "+money(decimal(r,"amount")),15,fg,true,4);label(item,("paid".equals(r.optString("status"))?"Pago":"Pendente")+(r.isNull("installment_info")?"":" • "+r.optString("installment_info")),13,muted,false,0);}
        detail=new AlertDialog.Builder(a,dialogTheme()).setTitle(cardLabel(id)+" • "+date(due)).setView(s).setPositiveButton("Fechar",null).create();detail.show();
    }
    private void openPurchase(){
        if(!available||busy||editing())return;if(!invoicesReady()){Toast.makeText(a,"Sincronize cartões e faturas primeiro.",Toast.LENGTH_LONG).show();return;}
        List<JSONObject> cards=new ArrayList<>();List<String> names=new ArrayList<>();JSONArray list=cardData.optJSONArray("cards");
        for(int i=0;i<list.length();i++){JSONObject c=list.optJSONObject(i);if(c.optBoolean("active")&&!c.isNull("closing_day")&&!c.isNull("due_day")){cards.add(c);names.add(cardLabel(c.optString("id")));}}
        if(cards.isEmpty()){Toast.makeText(a,"Cadastre um cartão ativo em Carteiras.",Toast.LENGTH_LONG).show();return;}
        ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        Spinner select=entrySelect(p,"Cartão",names.toArray(new String[0]));
        EditText title=entryField(p,"Descrição",InputType.TYPE_CLASS_TEXT,160),category=entryField(p,"Categoria",InputType.TYPE_CLASS_TEXT,100);
        EditText amount=entryField(p,"Valor de cada parcela (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14),count=entryField(p,"Número de parcelas",InputType.TYPE_CLASS_NUMBER,3);count.setText("1");
        final LocalDate[] purchase={LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))};
        TextView dateButton=control(p,"Data da compra: "+date(purchase[0].toString()),()->{},false);
        TextView preview=label(p,"Informe o valor para conferir o total.",14,fg,true,8);
        Runnable recalc=()->{try{JSONObject c=cards.get(select.getSelectedItemPosition());int n=NativeCardPolicy.number(count.getText().toString(),360);BigDecimal per=NativeWalletPolicy.amount(amount.getText().toString());int close=c.getInt("closing_day"),due=c.getInt("due_day");preview.setText("Total: "+money(NativeInvoicePolicy.total(per,n))+" • "+n+"x\nPrimeira fatura: "+date(NativeInvoicePolicy.due(purchase[0],close,due,0).toString())+"\nÚltima fatura: "+date(NativeInvoicePolicy.due(purchase[0],close,due,n-1).toString()));}catch(Exception ex){preview.setText("Informe valor e quantidade válidos.");}};
        TextWatcher watcher=new TextWatcher(){public void beforeTextChanged(CharSequence x,int st,int c,int after){}public void onTextChanged(CharSequence x,int st,int before,int c){recalc.run();}public void afterTextChanged(Editable e){}};
        amount.addTextChangedListener(watcher);count.addTextChangedListener(watcher);select.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> parent,View v,int pos,long id){recalc.run();}public void onNothingSelected(AdapterView<?> parent){}});
        dateButton.setOnClickListener(v->{android.app.DatePickerDialog picker=new android.app.DatePickerDialog(a,(view,y,m,d)->{purchase[0]=LocalDate.of(y,m+1,d);dateButton.setText("Data da compra: "+date(purchase[0].toString()));recalc.run();},purchase[0].getYear(),purchase[0].getMonthValue()-1,purchase[0].getDayOfMonth());picker.show();});
        TextView error=label(p,"",13,red,true,4);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Compra no cartão").setView(s).setNegativeButton("Cancelar",null).setPositiveButton("Salvar compra",null).create();entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONObject payload;try{JSONObject c=cards.get(select.getSelectedItemPosition());NativeDraft draft=new NativeDraft("expense","pending",purchase[0].toString(),amount.getText().toString(),title.getText().toString(),category.getText().toString(),"Conta Principal");payload=new JSONObject().put("p_card",c.getString("id")).put("p_revision",c.getLong("revision")).put("p_title",draft.title).put("p_category",draft.category).put("p_amount",draft.amount.toPlainString()).put("p_date",draft.date).put("p_count",NativeCardPolicy.number(count.getText().toString(),360));}catch(Exception ex){error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Confira os dados.");return;}
            submitInvoice(dialog,error,"purchase",payload,null);
        });
    }
    void receiptSelected(android.net.Uri uri){if(editing()&&receiptLabel!=null){selectedReceipt=uri;receiptLabel.setText(uri==null?"Nenhum comprovante selecionado":"Comprovante selecionado • será validado ao salvar");}}
    private void openPayment(String id,String due,JSONArray ids,BigDecimal amount){
        if(!available||busy||editing()||!invoicesReady())return;
        selectedReceipt=null;ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        label(p,cardLabel(id)+" • "+date(due),17,fg,true,6);label(p,money(amount),25,fg,true,8);
        label(p,"Liquidação integral de "+ids.length()+" lançamento(s), pela Conta Principal. Registre somente um pagamento já realizado. A baixa não poderá ser desfeita nesta versão.",14,muted,false,10);
        receiptLabel=label(p,"Nenhum comprovante selecionado",13,muted,false,6);
        control(p,"Selecionar comprovante",()->{try{android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);intent.putExtra(android.content.Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/jpeg","image/png","image/webp"});a.startActivityForResult(intent,81);}catch(Exception ex){receiptLabel.setText("Seletor de arquivos indisponível.");}},false);
        label(p,"PDF, JPG, PNG ou WEBP de até 10 MB. O arquivo será salvo de forma criptografada até a confirmação.",12,muted,false,8);
        TextView error=label(p,"",13,red,true,4);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Registrar pagamento").setView(s).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar baixa",null).create();entryDialog.setOnDismissListener(d->{entryDialog=null;selectedReceipt=null;receiptLabel=null;});entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(selectedReceipt==null){error.setText("Selecione o comprovante.");return;}
            try{JSONObject payload=new JSONObject().put("p_card",id).put("p_due",due).put("p_expected_ids",ids).put("p_amount",amount.toPlainString());submitInvoice(dialog,error,"payment",payload,selectedReceipt);}catch(Exception ex){error.setText("Pagamento inválido.");}
        });
    }
    private void submitInvoice(AlertDialog dialog,TextView error,String kind,JSONObject payload,android.net.Uri uri){
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
        invoiceSaver.save(kind,payload,uri,result->{if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Operação salva. Aguarde confirmação do servidor.",Toast.LENGTH_LONG).show();}else{error.setText(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
    }
    private void confirmReverse(JSONObject m){
        if(!available||busy||editing()||reversalQueued(m.optString("id")))return;
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Estornar transferência?").setMessage("Será registrado um movimento inverso na mesma data, preservando o histórico.").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            walletSaver.save("reverse","","","","",m.optString("id"),result->{if(!dialog.isShowing())return;if(result==null)dialog.dismiss();else{dialog.setMessage(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
        });
    }
    private void openTransfer(){
        if(!available||busy||editing()||walletData==null)return;
        ScrollView scroll=new ScrollView(a);LinearLayout p=column();pad(p,16);scroll.addView(p);
        label(p,"Movimentação interna entre Conta Principal e Reserva. O saldo será atualizado após confirmação do servidor.",14,muted,false,10);
        Spinner direction=entrySelect(p,"Direção",new String[]{"Conta Principal → Reserva","Reserva → Conta Principal"});
        EditText value=entryField(p,"Valor (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);
        final LocalDate[] due={LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))};
        TextView dateButton=control(p,"Data: "+date(due[0].toString()),()->{},false);
        dateButton.setOnClickListener(v->{android.app.DatePickerDialog picker=new android.app.DatePickerDialog(a,(view,y,m,d)->{due[0]=LocalDate.of(y,m+1,d);dateButton.setText("Data: "+date(due[0].toString()));},due[0].getYear(),due[0].getMonthValue()-1,due[0].getDayOfMonth());picker.getDatePicker().setMaxDate(System.currentTimeMillis());picker.show();});
        TextView error=label(p,"",13,red,true,4);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Nova transferência").setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",null).create();entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String amount;try{amount=NativeWalletPolicy.amount(value.getText().toString()).toPlainString();}catch(IllegalArgumentException ex){error.setText(ex.getMessage());return;}
            boolean forward=direction.getSelectedItemPosition()==0;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            walletSaver.save("transfer",forward?"Conta Principal":"Reserva",forward?"Reserva":"Conta Principal",amount,due[0].toString(),"",result->{if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Transferência registrada na fila.",Toast.LENGTH_SHORT).show();}else{error.setText(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
        });
    }
    String requestedCalendarMonth(){return calendarOpen&&available?calendarMonth.toString():null;}
    private LocalDate calendarToday(){return LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));}
    private void openCalendar(){
        if(!available||busy||editing())return;if(detail!=null){detail.dismiss();detail=null;}
        goalsOpen=false;calendarOpen=true;calendarDay=calendarToday();calendarMonth=java.time.YearMonth.from(calendarDay);calendarKind="all";calendarStatus="all";calendarWallet=null;calendarCategory=null;render();
    }
    private void changeCalendar(java.time.YearMonth next){
        if(next.isBefore(NativeCalendar.MIN)||next.isAfter(NativeCalendar.MAX)||busy)return;
        calendarMonth=next;calendarDay=next.equals(java.time.YearMonth.from(calendarToday()))?calendarToday():next.atDay(1);calendarWallet=null;calendarCategory=null;render();sync.run();
    }
    private void calendarFilter(LinearLayout p,String title,String[] choices,String[] values,String current,java.util.function.Consumer<String> change){
        Spinner spinner=entrySelect(p,title,choices);int index=0;for(int i=0;i<values.length;i++)if(Objects.equals(current,values[i]))index=i;spinner.setSelection(index);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> parent){}public void onItemSelected(AdapterView<?> parent,View v,int pos,long id){if(!Objects.equals(current,values[pos])){change.accept(values[pos]);render();}}});
    }
    private void calendar(LinearLayout p){
        control(p,"Voltar",()->{calendarOpen=false;render();},false);
        label(p,"Calendário financeiro",23,fg,true,8);
        LinearLayout nav=row();add(p,nav,8);
        TextView previous=text("‹",24,blue,true),heading=text(calendarMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy",BR)),18,fg,true),next=text("›",24,blue,true);
        previous.setGravity(Gravity.CENTER);next.setGravity(Gravity.CENTER);heading.setGravity(Gravity.CENTER);
        previous.setContentDescription("Mês anterior");next.setContentDescription("Próximo mês");heading.setContentDescription("Escolher mês e ano");
        nav.addView(previous,new LinearLayout.LayoutParams(dp(48),dp(48)));nav.addView(heading,new LinearLayout.LayoutParams(0,dp(48),1));nav.addView(next,new LinearLayout.LayoutParams(dp(48),dp(48)));
        previous.setOnClickListener(v->changeCalendar(calendarMonth.minusMonths(1)));next.setOnClickListener(v->changeCalendar(calendarMonth.plusMonths(1)));heading.setOnClickListener(v->chooseCalendarMonth());
        control(p,"Hoje",()->changeCalendar(java.time.YearMonth.from(calendarToday())),false);
        control(p,"Atualizar mês",sync,false);
        JSONArray data=null;long loaded=0;
        if(identity.optString("month").equals(calendarMonth.atDay(1).toString())){data=identity.optJSONArray("rows");loaded=validated;}
        else{JSONObject cache=identity.optJSONObject("calendar");JSONObject c=cache==null?null:cache.optJSONObject(calendarMonth.toString());if(c!=null){data=c.optJSONArray("rows");loaded=c.optLong("loaded");}}
        if(data==null){label(p,"Mês ainda não sincronizado ou acima do limite local. Conecte-se e toque em Atualizar mês. Nenhum saldo foi presumido.",14,muted,false,8);return;}
        label(p,"Dados de "+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,BR).format(new Date(loaded))+" • Fila pendente não incluída",12,muted,false,8);
        List<NativeCalendar.Entry> entries=new ArrayList<>();Set<String> wallets=new TreeSet<>(),categories=new TreeSet<>();
        try{for(int i=0;i<data.length();i++){JSONObject x=data.getJSONObject(i);String w=x.isNull("wallet_name")?"Carteira não informada":x.getString("wallet_name"),c=x.isNull("category_name")?"Sem categoria":x.getString("category_name");wallets.add(w);categories.add(c);
            entries.add(new NativeCalendar.Entry(x.getString("id"),LocalDate.parse(x.getString("due_date")),x.getString("type"),x.getString("status"),decimal(x,"amount"),x.optString("title","Sem descrição"),c,w,x.isNull("card_id")?"":x.getString("card_id"),!x.isNull("card_reference_date"),x.isNull("installment_info")?"":x.getString("installment_info"),!x.isNull("recurrence_id"),x.optBoolean("auto_debit")));}}
        catch(Exception ex){label(p,"Dados inválidos. Sincronize novamente.",14,red,true,8);return;}
        if(calendarWallet!=null&&!wallets.contains(calendarWallet))calendarWallet=null;if(calendarCategory!=null&&!categories.contains(calendarCategory))calendarCategory=null;
        calendarFilter(p,"Tipo",new String[]{"Todos","Receitas","Despesas avulsas","Faturas"},new String[]{"all","income","expense","invoice"},calendarKind,v->calendarKind=v);
        calendarFilter(p,"Situação",new String[]{"Todos","Liquidados","Pendentes","Em atraso"},new String[]{"all","paid","pending","overdue"},calendarStatus,v->calendarStatus=v);
        List<String> wn=new ArrayList<>();wn.add("Todas");wn.addAll(wallets);String[] wv=wn.toArray(new String[0]);wv[0]=null;
        calendarFilter(p,"Carteira",wn.toArray(new String[0]),wv,calendarWallet,v->calendarWallet=v);
        List<String> cn=new ArrayList<>();cn.add("Todas");cn.addAll(categories);String[] cv=cn.toArray(new String[0]);cv[0]=null;
        calendarFilter(p,"Categoria",cn.toArray(new String[0]),cv,calendarCategory,v->calendarCategory=v);
        NativeCalendar.Result result=NativeCalendar.calculate(entries,calendarMonth,calendarToday(),calendarKind,calendarStatus,calendarWallet,calendarCategory);
        LinearLayout summary=card(p,surface);label(summary,"Resumo do mês filtrado",17,fg,true,8);
        label(summary,"Receitas recebidas: "+money(result.paidIncome),14,green,true,4);label(summary,"A receber: "+money(result.pendingIncome),14,green,false,4);label(summary,"Despesas pagas: "+money(result.paidExpense),14,red,true,4);label(summary,"A pagar: "+money(result.pendingExpense),14,red,false,4);label(summary,"Em atraso: "+money(result.overdue),14,red,false,4);label(summary,"Resultado liquidado: "+money(result.net()),15,fg,true,4);label(summary,result.count+" lançamento(s)",12,muted,false,0);
        LinearLayout grid=card(p,surface),week=row();add(grid,week,4);
        for(String name:new String[]{"Dom","Seg","Ter","Qua","Qui","Sex","Sáb"}){TextView cell=text(name,11,muted,true);cell.setGravity(Gravity.CENTER);week.addView(cell,new LinearLayout.LayoutParams(0,dp(24),1));}
        List<LocalDate> days=NativeCalendar.cells(calendarMonth);
        for(int i=0;i<days.size();i+=7){LinearLayout lineRow=row();add(grid,lineRow,3);for(int j=0;j<7;j++){
            LocalDate d=days.get(i+j);LinearLayout tile=column();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(68),1);lp.setMargins(dp(1),0,dp(1),0);lineRow.addView(tile,lp);if(d==null)continue;
            NativeCalendar.Day day=result.days.get(d);clickStyle(tile,d.equals(calendarDay)?(dark?color("#263D5A"):color("#E6EEFF")):bg,8);
            TextView number=label(tile,String.valueOf(d.getDayOfMonth()),14,d.equals(calendarToday())?blue:fg,true,1);number.setGravity(Gravity.CENTER);
            String marks="";if(day!=null){boolean inc=false,exp=false,inv=false;for(NativeCalendar.Event ev:day.events.values()){inc|="income".equals(ev.kind);exp|="expense".equals(ev.kind);inv|="invoice".equals(ev.kind);}marks=(inc?"R ":"")+(exp?"D ":"")+(inv?"F ":"")+(day.overdue>0?"!":"");TextView mark=label(tile,marks.trim(),10,day.overdue>0?red:blue,true,1);mark.setGravity(Gravity.CENTER);TextView n=label(tile,String.valueOf(day.events.size()),10,muted,false,0);n.setGravity(Gravity.CENTER);}
            tile.setContentDescription(date(d.toString())+(day==null?", sem eventos":", "+day.events.size()+" eventos"+(day.overdue>0?", em atraso":"")));tile.setFocusable(true);tile.setOnClickListener(v->{calendarDay=d;render();});
        }}
        label(p,"R Receita • D Despesa • F Fatura • ! Atraso",12,muted,false,8);
        label(p,date(calendarDay.toString()),18,fg,true,8);
        NativeCalendar.Day selectedDay=result.days.get(calendarDay);
        if(selectedDay==null){label(p,"Nenhum lançamento neste dia com os filtros selecionados.",14,muted,false,8);return;}
        label(p,"Receitas: "+money(selectedDay.income)+" • Despesas: "+money(selectedDay.expense),14,fg,true,8);
        for(NativeCalendar.Event event:selectedDay.events.values()){
            NativeCalendar.Entry first=event.rows.get(0);boolean invoice="invoice".equals(event.kind);
            LinearLayout item=card(p,surface);label(item,invoice?"Fatura • "+cardLabel(first.card):first.title,16,fg,true,4);label(item,money(event.paid.add(event.pending)),18,first.income()?green:red,true,4);label(item,event.status(),13,event.overdue?red:muted,true,5);
            if(invoice){label(item,"Pago: "+money(event.paid)+" • Pendente: "+money(event.pending),13,fg,false,5);for(NativeCalendar.Entry e:event.rows)label(item,e.title+" • "+money(e.amount)+" • "+(e.paid()?"Pago":"Pendente")+(e.installment.isEmpty()?"":" • "+e.installment),12,muted,false,3);control(item,"Abrir carteiras e faturas",()->navigate(2),false);}
            else{label(item,first.category+" • "+first.wallet+(first.recurring?" • Recorrente":"")+(first.installment.isEmpty()?"":" • Parcela "+first.installment)+(first.auto?" • Baixa automática":""),13,muted,false,4);}
        }
        if(calendarMonth.atDay(1).toString().equals(identity.optString("month")))control(p,"Abrir lançamentos do mês atual",()->navigate(1),false);
    }
    private void chooseCalendarMonth(){
        if(busy||!available)return;
        LinearLayout p=column();pad(p,16);NumberPicker year=new NumberPicker(a);year.setMinValue(2000);year.setMaxValue(2100);year.setValue(calendarMonth.getYear());
        NumberPicker monthPicker=new NumberPicker(a);monthPicker.setMinValue(1);monthPicker.setMaxValue(12);monthPicker.setValue(calendarMonth.getMonthValue());
        label(p,"Ano",14,fg,true,4);add(p,year,8);label(p,"Mês",14,fg,true,4);add(p,monthPicker,8);
        detail=new AlertDialog.Builder(a,dialogTheme()).setTitle("Escolher mês e ano").setView(p).setNegativeButton("Cancelar",null).setPositiveButton("Abrir",(d,w)->changeCalendar(java.time.YearMonth.of(year.getValue(),monthPicker.getValue()))).create();detail.show();
    }
    private void openGoals(){if(!available||busy||editing())return;if(detail!=null){detail.dismiss();detail=null;}goalsOpen=true;goalPage=0;render();}
    private boolean goalQueued(String id){
        for(int i=0;i<outbox.length();i++){JSONObject item=outbox.optJSONObject(i);if(item==null||!"goal".equals(item.optString("kind"))||NativeMutationPolicy.terminal(item.optString("result")))continue;JSONObject x=item.optJSONObject("payload");if(x!=null&&id.equals(x.optString("p_goal")))return true;}return false;
    }
    private void goals(LinearLayout p){
        control(p,"Voltar",()->{goalsOpen=false;render();},false);
        label(p,"Caixinhas e metas",23,fg,true,8);
        if(goalData==null){label(p,"Sincronize após instalar a Fase 37.",14,muted,false,8);control(p,"Sincronizar agora",sync,true);return;}
        JSONArray entries=goalData.optJSONArray("goals"),history=goalData.optJSONArray("history");JSONObject wallets=goalData.optJSONObject("wallets");
        BigDecimal total=BigDecimal.ZERO;Map<String,String> names=new HashMap<>();
        for(int i=0;i<entries.length();i++){JSONObject g=entries.optJSONObject(i);total=total.add(decimal(g,"balance"));names.put(g.optString("id"),g.optString("title"));}
        LinearLayout summary=card(p,color("#1D4ED8"));label(summary,"Total guardado",14,color("#DBEAFE"),false,5);label(summary,money(total),28,Color.WHITE,true,8);label(summary,"Conta Principal livre: "+money(decimal(wallets,"Conta Principal")),14,Color.WHITE,false,5);label(summary,"Reserva livre: "+money(decimal(wallets,"Reserva")),14,Color.WHITE,false,5);label(summary,"Posição de "+date(goalData.optString("today"))+" • Valores confirmados",12,color("#DBEAFE"),false,0);
        if(NativeGoalPolicy.manages(accountRole))control(p,"+ Nova caixinha",()->openGoal(null),true);
        if(entries.length()==0)label(p,"Nenhuma caixinha criada.",14,muted,false,8);
        for(int i=0;i<entries.length();i++){
            JSONObject g=entries.optJSONObject(i);String id=g.optString("id");boolean archived=g.optBoolean("archived"),queued=goalQueued(id);BigDecimal balance=decimal(g,"balance"),target=decimal(g,"target_amount");
            LinearLayout item=card(p,surface);label(item,g.optString("title"),18,fg,true,5);
            BigDecimal pct=NativeGoalPolicy.percent(target,balance);
            label(item,archived?"Arquivada":balance.compareTo(target)>=0?"Meta atingida":pct.toPlainString().replace('.',',')+"% concluído",14,archived?muted:green,true,5);
            bar(item,"Guardado",balance,target,green);label(item,"Meta: "+money(target)+" • Faltam "+money(NativeGoalPolicy.remaining(target,balance)),14,fg,false,5);
            label(item,g.isNull("target_date")?"Sem prazo":"Prazo: "+date(g.optString("target_date")),13,muted,false,5);
            if(!archived&&!g.isNull("target_date")&&g.optString("target_date").compareTo(goalData.optString("today"))<0&&balance.compareTo(target)<0)label(item,"Prazo vencido",13,red,true,5);
            if(queued){label(item,"Operação aguardando sincronização",13,blue,true,5);continue;}
            if(NativeGoalPolicy.moves(accountRole,archived)){control(item,"Guardar dinheiro",()->openGoalMove(g,"deposit"),true);if(balance.signum()>0)control(item,"Resgatar dinheiro",()->openGoalMove(g,"withdrawal"),false);}
            if(!archived&&NativeGoalPolicy.manages(accountRole))control(item,"Editar meta",()->openGoal(g),false);
            if(NativeGoalPolicy.archive(accountRole,archived,balance))control(item,archived?"Reativar":"Arquivar",()->archiveGoal(g),false);
        }
        label(p,"Histórico de movimentações",18,fg,true,8);
        int pages=Math.max(1,(history.length()+49)/50);goalPage=Math.min(goalPage,pages-1);
        for(int i=goalPage*50;i<Math.min(history.length(),goalPage*50+50);i++){JSONObject m=history.optJSONObject(i);LinearLayout item=card(p,surface);label(item,("deposit".equals(m.optString("kind"))?"Valor guardado":"Resgate")+" • "+names.getOrDefault(m.optString("goal_id"),"Caixinha"),15,fg,true,4);label(item,money(decimal(m,"amount")),16,fg,true,4);label(item,date(m.optString("movement_date"))+" • "+m.optString("wallet_name")+(identity.optString("user").equals(m.optString("created_by"))?" • Você":" • Integrante"),13,muted,false,0);}
        if(history.length()==0)label(p,"Nenhuma movimentação registrada.",14,muted,false,8);
        label(p,"Página "+(goalPage+1)+" de "+pages+" • "+history.length()+" registros disponíveis",13,muted,false,5);
        if(goalPage>0)control(p,"Página anterior",()->{goalPage--;render();},false);
        if(goalPage+1<pages)control(p,"Próxima página",()->{goalPage++;render();},false);
        if(goalData.optLong("history_count")>history.length())label(p,"Histórico local limitado às 300 movimentações mais recentes.",12,muted,false,5);
        label(p,"As operações offline não alteram os saldos confirmados até sincronizar. Movimentações recebem a data da confirmação no servidor.",12,muted,false,0);
    }
    private void goalDialog(String title,ScrollView view,TextView error,java.util.concurrent.Callable<JSONObject> data){
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle(title).setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",null).create();entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{JSONObject payload;try{payload=data.call();}catch(Exception ex){error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Confira os dados.");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            goalSaver.save(payload,result->{if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Operação salva na fila.",Toast.LENGTH_SHORT).show();}else{error.setText(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
        });
    }
    private void openGoal(JSONObject g){
        if(!available||busy||editing()||goalData==null||!NativeGoalPolicy.manages(accountRole))return;
        String id=g==null?UUID.randomUUID().toString():g.optString("id");if(goalQueued(id))return;
        ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        EditText name=entryField(p,"Nome da caixinha",InputType.TYPE_CLASS_TEXT,100),target=entryField(p,"Valor da meta (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);
        final LocalDate[] deadline={null};
        if(g!=null){name.setText(g.optString("title"));target.setText(g.optString("target_amount"));if(!g.isNull("target_date"))deadline[0]=LocalDate.parse(g.optString("target_date"));}
        TextView dateButton=control(p,deadline[0]==null?"Prazo: sem data":"Prazo: "+date(deadline[0].toString()),()->{},false);
        dateButton.setOnClickListener(v->{LocalDate d=deadline[0]==null?LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")):deadline[0];new android.app.DatePickerDialog(a,(view,y,m,day)->{deadline[0]=LocalDate.of(y,m+1,day);dateButton.setText("Prazo: "+date(deadline[0].toString()));},d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();});
        control(p,"Remover prazo",()->{deadline[0]=null;dateButton.setText("Prazo: sem data");},false);
        TextView error=label(p,"",13,red,true,4);
        goalDialog(g==null?"Nova caixinha":"Editar meta",s,error,()->new JSONObject().put("p_action","save").put("p_goal",id).put("p_revision",g==null?JSONObject.NULL:g.getLong("revision")).put("p_title",NativeGoalPolicy.title(name.getText().toString())).put("p_target",NativeWalletPolicy.amount(target.getText().toString()).toPlainString()).put("p_date",deadline[0]==null?JSONObject.NULL:NativeGoalPolicy.date(deadline[0].toString())));
    }
    private void openGoalMove(JSONObject g,String kind){
        if(!available||busy||editing()||goalData==null||goalQueued(g.optString("id"))||!NativeGoalPolicy.moves(accountRole,g.optBoolean("archived")))return;
        boolean deposit="deposit".equals(kind);ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        label(p,g.optString("title")+" • "+money(decimal(g,"balance")),17,fg,true,8);label(p,"Saldo confirmado. O servidor verificará novamente o saldo antes da movimentação.",13,muted,false,8);
        Spinner wallet=entrySelect(p,deposit?"Carteira de origem":"Carteira de destino",new String[]{"Conta Principal","Reserva"});
        EditText value=entryField(p,"Valor (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);
        TextView error=label(p,"",13,red,true,4);
        goalDialog(deposit?"Guardar dinheiro":"Resgatar dinheiro",s,error,()->new JSONObject().put("p_action","move").put("p_goal",g.optString("id")).put("p_kind",kind).put("p_wallet",wallet.getSelectedItem().toString()).put("p_amount",NativeWalletPolicy.amount(value.getText().toString()).toPlainString()));
    }
    private void archiveGoal(JSONObject g){
        if(!available||busy||editing()||goalQueued(g.optString("id"))||!NativeGoalPolicy.archive(accountRole,g.optBoolean("archived"),decimal(g,"balance")))return;
        boolean archived=g.optBoolean("archived");ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        label(p,g.optString("title"),17,fg,true,8);label(p,archived?"A meta voltará a ficar disponível para movimentações.":"A caixinha está vazia. Seu histórico será preservado.",14,muted,false,8);
        TextView error=label(p,"",13,red,true,4);
        goalDialog(archived?"Reativar caixinha":"Arquivar caixinha",s,error,()->new JSONObject().put("p_action","archive").put("p_goal",g.optString("id")).put("p_revision",g.getLong("revision")).put("p_archived",!archived));
    }
    private void more(LinearLayout p){
        label(p,"Mais",23,fg,true,12);
        if(available){control(p,"Calendário financeiro",this::openCalendar,true);control(p,"Caixinhas e metas financeiras",this::openGoals,true);control(p,"Despesas recorrentes",this::openRecurring,true);control(p,"Histórico de lançamentos",this::openHistory,true);control(p,"Relatórios PDF e CSV",this::openReports,true);JSONObject box=identity.optJSONObject("inbox");control(p,"Central de notificações"+(box!=null?" • "+box.optInt("unread")+" não lidas":""),this::openInbox,true);}
        LinearLayout profile=card(p,surface);label(profile,"Conta e família",17,fg,true,8);label(profile,available?member:"Sessão protegida",15,fg,true,4);
        if(available){label(profile,"Conta: "+(accountEmail.isEmpty()?"Valide online":accountEmail),14,fg,false,5);label(profile,"Família: "+familyCode,14,fg,true,5);label(profile,"Perfil: "+("admin".equals(accountRole)?"Administrador":"member".equals(accountRole)?"Integrante":"Valide online"),14,muted,false,5);label(profile,"O código acima identifica o vínculo para conferência. Não é um convite.",12,muted,false,8);}label(profile,available?"Última sincronização: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,BR).format(new Date(validated)):"Validação online necessária",13,muted,false,8);control(profile,"Sincronizar agora",sync,true);
        if(available&&NativeAdminPolicy.admin(accountRole))control(profile,"Administração familiar e auditoria",this::openAdmin,true);
        LinearLayout help=card(p,surface);label(help,"Sobre e acesso à versão web",17,fg,true,8);
        label(help,"Financeiro PRO "+BuildConfig.VERSION_NAME+" • Canal beta",14,fg,true,5);
        label(help,"Cadastro de contas, entrada por convite, backup integral e configurações de e-mail/Telegram permanecem disponíveis na web. O navegador exige a própria autenticação.",13,muted,false,8);
        control(help,"Abrir Financeiro PRO na web",()->{try{a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://financesfamily.vercel.app/")));}catch(android.content.ActivityNotFoundException ex){Toast.makeText(a,"Navegador indisponível.",Toast.LENGTH_LONG).show();}},false);
        LinearLayout appearance=card(p,surface);label(appearance,"Aparência",17,fg,true,8);String[] modes={"Sistema","Claro","Escuro"};int mode=a.getSharedPreferences("native_appearance",Context.MODE_PRIVATE).getInt("theme",0);
        RadioGroup group=new RadioGroup(a);group.setOrientation(RadioGroup.VERTICAL);for(int i=0;i<modes.length;i++){RadioButton b=new RadioButton(a);b.setId(100+i);b.setText(modes[i]);b.setTextColor(fg);b.setButtonTintList(ColorStateList.valueOf(blue));b.setMinHeight(dp(48));group.addView(b);}group.check(100+mode);add(appearance,group,0);
        group.setOnCheckedChangeListener((g,id)->{a.getSharedPreferences("native_appearance",Context.MODE_PRIVATE).edit().putInt("theme",id-100).apply();buildShell();updateSubtitle();});
        LinearLayout security=card(p,surface);label(security,"Segurança e biometria",17,fg,true,8);
        android.content.SharedPreferences securityPrefs=a.getSharedPreferences("native_security",Context.MODE_PRIVATE);
        CheckBox bio=new CheckBox(a);bio.setText("Permitir biometria forte do Android");bio.setTextColor(fg);bio.setChecked(MainActivity.biometricEnabled(a));bio.setEnabled(android.os.Build.VERSION.SDK_INT>=30);add(security,bio,4);
        bio.setOnCheckedChangeListener((b,on)->securityPrefs.edit().putBoolean("biometric",on).apply());
        label(security,"Android 11 ou superior: impressão digital ou rosto, quando classificados como biometria forte. PIN, padrão ou senha continuam disponíveis.",12,muted,false,8);
        label(security,"Bloquear ao retornar após",13,fg,true,4);
        RadioGroup delays=new RadioGroup(a);int[] seconds={0,30,60,300};String[] delayLabels={"Imediatamente","30 segundos","1 minuto","5 minutos"};
        for(int i=0;i<seconds.length;i++){RadioButton option=new RadioButton(a);option.setId(18000+seconds[i]);option.setText(delayLabels[i]);option.setTextColor(fg);delays.addView(option);}
        delays.check(18000+MainActivity.lockDelay(a));delays.setOnCheckedChangeListener((g,id)->securityPrefs.edit().putInt("lock_delay",id-18000).apply());add(security,delays,4);
        label(security,"Ao apagar a tela, a sessão será bloqueada. Operações já salvas continuam na fila protegida.",12,muted,false,8);
        LinearLayout offline=card(p,surface);label(offline,"Modo offline",17,fg,true,8);label(offline,"Consulta dos dados do mês armazenados no dispositivo por até 24 horas após a última validação online.",14,muted,false,8);label(offline,"Cadastre, edite e exclua lançamentos avulsos autorizados offline. A fila mantém alterações até a confirmação. Transferências e estornos autorizados também usam a fila. Compras no cartão, pagamentos de faturas e caixinhas também usam a fila protegida. A gestão das recorrências requer conexão com o servidor.",14,muted,false,0);
        LinearLayout background=card(p,surface);label(background,"Sincronização em segundo plano",17,fg,true,8);
        CheckBox autoSync=new CheckBox(a);autoSync.setText("Sincronizar automaticamente com o Supabase");autoSync.setTextColor(fg);autoSync.setChecked(NativeBackgroundSync.enabled(a));autoSync.setEnabled(available);add(background,autoSync,4);
        TextView syncStatus=label(background,NativeBackgroundSync.status(a),13,muted,false,5);
        autoSync.setOnCheckedChangeListener((b,on)->{if(!available||busy)return;NativeBackgroundSync.setEnabled(a,on);syncStatus.setText(on?"Agendamento solicitado ao Android":NativeBackgroundSync.status(a));});
        label(background,"Consulta em segundo plano a cada 30 minutos, sujeita ao Android. Com o app aberto: a cada 3 minutos sem pendências, ou 30 segundos com fila. Falhas consecutivas aumentam o intervalo. A sincronização manual continua disponível.",12,muted,false,8);
        LinearLayout alerts=card(p,surface);label(alerts,"Notificações e atualizações",17,fg,true,8);
        label(alerts,"Alertas nativos, sem nomes nem valores. As despesas usam a última cópia válida do mês.",13,muted,false,8);
        control(alerts,NativeNotifications.enabled(a)?"Configurar notificações do Android":"Permitir notificações",()->NativeNotifications.settings(a),true);
        android.content.SharedPreferences alertPrefs=a.getSharedPreferences("native_alert_settings",Context.MODE_PRIVATE);
        CheckBox dueEnabled=new CheckBox(a);dueEnabled.setText("Lembretes de despesas");dueEnabled.setTextColor(fg);dueEnabled.setChecked(alertPrefs.getBoolean("due_enabled",true));add(alerts,dueEnabled,4);
        dueEnabled.setOnCheckedChangeListener((b,on)->{alertPrefs.edit().putBoolean("due_enabled",on).apply();if(!on)NativeNotifications.cancelDue(a);});
        control(alerts,"Testar notificação do Android",()->NativeNotifications.test(a),false);
        CheckBox newVersions=new CheckBox(a);newVersions.setText("Avisar novas versões");newVersions.setTextColor(fg);newVersions.setChecked(alertPrefs.getBoolean("updates_enabled",true));add(alerts,newVersions,4);
        newVersions.setOnCheckedChangeListener((b,on)->NativeNotifications.setUpdateAlerts(a,on));
        JSONObject shared=identity==null?null:identity.optJSONObject("reminder_preferences");
        if(shared!=null){
            JSONObject pref=shared.optJSONObject("preferences");
            label(alerts,"Preferências da sua conta • sincronizadas com a web",14,fg,true,5);
            label(alerts,"Horário: "+String.format(BR,"%02d:00",pref.optInt("reminder_hour"))+" • 5 dias: "+(pref.optBoolean("due5")?"Sim":"Não")+" • 3 dias: "+(pref.optBoolean("due3")?"Sim":"Não"),13,muted,false,4);
            label(alerts,"No dia: "+(pref.optBoolean("due0")?"Sim":"Não")+" • Dia seguinte: "+(pref.optBoolean("overdue")?"Sim":"Não")+" • Faturas: "+(pref.optBoolean("invoices")?"Sim":"Não"),13,muted,false,6);
            control(alerts,"Editar preferências web e Android",()->openReminderPreferences(pref),false);
        }else{
        label(alerts,"Preferências locais • sincronize após instalar a migração 040.",13,muted,false,5);
        CheckBox today=new CheckBox(a);today.setText("Despesas vencendo hoje");today.setTextColor(fg);today.setChecked(alertPrefs.getBoolean("due_today",true));add(alerts,today,4);
        today.setOnCheckedChangeListener((b,on)->alertPrefs.edit().putBoolean("due_today",on).apply());
        CheckBox upcoming=new CheckBox(a);upcoming.setText("Despesas próximas do vencimento");upcoming.setTextColor(fg);upcoming.setChecked(alertPrefs.getBoolean("due_upcoming",true));add(alerts,upcoming,4);
        upcoming.setOnCheckedChangeListener((b,on)->alertPrefs.edit().putBoolean("due_upcoming",on).apply());
        CheckBox invoices=new CheckBox(a);invoices.setText("Faturas de cartão pendentes");invoices.setTextColor(fg);invoices.setChecked(alertPrefs.getBoolean("invoices",true));add(alerts,invoices,4);
        invoices.setOnCheckedChangeListener((b,on)->alertPrefs.edit().putBoolean("invoices",on).apply());
        CheckBox overdue=new CheckBox(a);overdue.setText("Incluir despesas atrasadas");overdue.setTextColor(fg);overdue.setChecked(alertPrefs.getBoolean("overdue",true));add(alerts,overdue,4);
        overdue.setOnCheckedChangeListener((b,on)->alertPrefs.edit().putBoolean("overdue",on).apply());
        label(alerts,"Antecedência dos lembretes",13,fg,true,4);
        RadioGroup lead=new RadioGroup(a);int[] days={1,3,5};for(int d:days){RadioButton option=new RadioButton(a);option.setId(1700+d);option.setText(d+" dia(s) antes");option.setTextColor(fg);lead.addView(option);}
        lead.check(1700+alertPrefs.getInt("due_days",3));lead.setOnCheckedChangeListener((g,id)->alertPrefs.edit().putInt("due_days",id-1700).apply());add(alerts,lead,4);
        }
        CheckBox income=new CheckBox(a);income.setText("Receitas previstas para hoje");income.setTextColor(fg);income.setChecked(alertPrefs.getBoolean("income",false));add(alerts,income,4);
        income.setOnCheckedChangeListener((b,on)->alertPrefs.edit().putBoolean("income",on).apply());
        label(alerts,"Receitas previstas, permissão do Android, avisos de versão e Wi-Fi são configurações deste aparelho.",12,muted,false,6);
        CheckBox wifi=new CheckBox(a);wifi.setText("Baixar APK automaticamente via Wi-Fi não tarifado");wifi.setTextColor(fg);wifi.setChecked(NativeUpdater.autoWifi(a));add(alerts,wifi,4);
        wifi.setOnCheckedChangeListener((b,on)->{a.getSharedPreferences("native_updates",Context.MODE_PRIVATE).edit().putBoolean("auto_wifi",on).apply();NativeNotifications.refreshUpdates(a);});
        label(alerts,"Consulta ao reabrir o app e tarefas periódicas a cada 30 minutos (o Android pode adiar). O download em Wi-Fi é opcional; a instalação exige confirmação.",12,muted,false,8);
        LinearLayout updates=card(p,surface);label(updates,"Atualizações do aplicativo",17,fg,true,8);label(updates,"Versão instalada: "+BuildConfig.VERSION_NAME,14,muted,false,8);label(updates,"Baixe novas versões assinadas pelo mesmo desenvolvedor. O Android solicitará sua confirmação.",13,muted,false,8);control(updates,"Verificar atualizações",checkUpdates,true);
        control(updates,"Diagnóstico de avisos de versão",()->new AlertDialog.Builder(a,dialogTheme()).setTitle("Diagnóstico de atualizações").setMessage(NativeUpdater.diagnostics(a)).setPositiveButton("OK",null).show(),false);
        control(p,"Sair e apagar dados locais",logout,false);label(p,"Financeiro PRO • "+BuildConfig.VERSION_NAME+" • Android nativo",12,muted,false,0);
    }
    JSONObject requestedAdmin(){
        if(!available||!adminOpen||!NativeAdminPolicy.admin(accountRole))return null;
        try{return new JSONObject().put("page",adminPage).put("member_page",memberPage).put("table",adminTable).put("operation",adminOperation);}catch(JSONException e){return null;}
    }
    private void openAdmin(){
        if(!available||busy||editing()||!NativeAdminPolicy.admin(accountRole))return;
        historyOpen=false;inboxOpen=false;recurringOpen=false;calendarOpen=false;goalsOpen=false;adminOpen=true;adminPage=0;memberPage=0;adminTable="all";adminOperation="all";render();sync.run();
    }
    private boolean adminOnline(){android.net.ConnectivityManager cm=a.getSystemService(android.net.ConnectivityManager.class);android.net.NetworkCapabilities nc=cm.getNetworkCapabilities(cm.getActiveNetwork());return nc!=null&&nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);}
    private boolean adminFresh(boolean online){JSONObject data=identity==null?null:identity.optJSONObject("admin_snapshot");return available&&data!=null&&NativeReleasePolicy.adminFresh(accountRole,online,System.currentTimeMillis(),data.optLong("loaded"));}
    void protectAdmin(boolean online){if(adminOpen&&adminVisible&&!adminFresh(online)){if(entryDialog!=null)entryDialog.dismiss();if(detail!=null)detail.dismiss();adminVisible=false;render();}}
    private void admin(LinearLayout p){
        label(p,"Administração familiar",23,fg,true,6);
        label(p,"Acesso exclusivo de administradores. Operações exigem internet e validação do vínculo no servidor.",13,muted,false,8);
        control(p,"Voltar",()->{adminOpen=false;render();},false);control(p,"Atualizar administração",sync,false);
        JSONObject data=identity==null?null:identity.optJSONObject("admin_snapshot");
        if(!adminFresh(adminOnline())){label(p,"Administração exige conexão e consulta recente (até 5 minutos). Atualize para visualizar os dados.",14,muted,false,8);return;}
        if(data==null||data.optInt("page",-1)!=adminPage||data.optInt("member_page",-1)!=memberPage||!adminTable.equals(data.optString("table"))||!adminOperation.equals(data.optString("operation"))){label(p,"Consulta indisponível. Conecte-se e atualize.",14,muted,false,8);control(p,"Redefinir filtros",()->{adminPage=0;memberPage=0;adminTable="all";adminOperation="all";render();sync.run();},false);return;}
        label(p,"Última consulta: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,BR).format(new Date(data.optLong("loaded"))),12,muted,false,6);
        adminVisible=true;
        label(p,"Integrantes • página "+(memberPage+1),18,fg,true,8);
        control(p,"Gerar convite familiar",this::inviteMember,true);
        JSONArray members=data.optJSONArray("members");
        for(int i=0;i<members.length();i++){
            JSONObject r=members.optJSONObject(i);LinearLayout c=card(p,surface);String id=r.optString("user_id"),role=r.optString("role"),self=identity.optString("user");
            label(c,NativeReport.label(r.optString("label"),"Integrante")+(self.equals(id)?" • Você":""),16,fg,true,5);
            label(c,NativeAdminPolicy.admin(role)?"Administrador":"Integrante",13,NativeAdminPolicy.admin(role)?blue:muted,true,5);
            if(NativeAdminPolicy.canRemove(accountRole,self,id,role))control(c,"Desvincular integrante",()->removeMember(r),false);
        }
        if(memberPage>0)control(p,"Integrantes • página anterior",()->moveAdmin(adminPage,memberPage-1),false);
        if(data.optBoolean("members_more"))control(p,"Integrantes • próxima página",()->moveAdmin(adminPage,memberPage+1),false);
        label(p,"Auditoria de alterações",19,fg,true,8);
        label(p,NativeAdminPolicy.tableLabel(adminTable)+" • "+NativeAdminPolicy.operationLabel(adminOperation),13,muted,false,5);
        control(p,"Filtrar auditoria",this::adminFilters,true);
        JSONArray audit=data.optJSONArray("audit");
        if(audit.length()==0)label(p,"Nenhum evento encontrado nesta página.",14,muted,false,8);
        for(int i=0;i<audit.length();i++){
            JSONObject r=audit.optJSONObject(i);LinearLayout c=card(p,surface);String op=r.optString("operation");
            label(c,NativeAdminPolicy.operationLabel(op)+" • "+NativeAdminPolicy.tableLabel(r.optString("table")),16,"DELETE".equals(op)?red:"INSERT".equals(op)?green:blue,true,5);
            String stamp=r.optString("created");try{stamp=java.time.OffsetDateTime.parse(stamp).atZoneSameInstant(java.time.ZoneId.of("America/Sao_Paulo")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));}catch(Exception ignored){}
            label(c,NativeReport.label(r.optString("actor"),"Sistema/autor não informado")+" • "+stamp,13,muted,false,5);
            JSONObject changes=r.optJSONObject("changes");
            if(changes!=null&&changes.length()>0)control(c,"Ver alterações",()->adminDetails(r),false);
            else label(c,"Evento registrado. Campos detalhados não disponíveis nesta tela.",12,muted,false,5);
        }
        label(p,"Auditoria • página "+(adminPage+1),13,muted,true,4);
        if(adminPage>0)control(p,"Auditoria • página anterior",()->moveAdmin(adminPage-1,memberPage),false);
        if(data.optBoolean("more"))control(p,"Auditoria • próxima página",()->moveAdmin(adminPage+1,memberPage),false);
        label(p,"A auditoria é somente leitura e mostra campos selecionados. Convites e outros dados sensíveis não são exibidos no histórico.",12,muted,false,8);
    }
    private void moveAdmin(int page,int members){
        if(busy||editing()||page<0||page>1999||members<0||members>1999)return;
        adminPage=page;memberPage=members;render();sync.run();
    }
    private void adminFilters(){
        if(busy||editing()||!NativeAdminPolicy.admin(accountRole))return;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        Spinner table=entrySelect(form,"Módulo",NativeAdminPolicy.LABELS),op=entrySelect(form,"Operação",NativeAdminPolicy.OP_LABELS);
        table.setSelection(Arrays.asList(NativeAdminPolicy.TABLES).indexOf(adminTable));op.setSelection(Arrays.asList(NativeAdminPolicy.OPERATIONS).indexOf(adminOperation));
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Filtros da auditoria").setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog d=entryDialog;
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(busy)return;adminTable=NativeAdminPolicy.TABLES[table.getSelectedItemPosition()];adminOperation=NativeAdminPolicy.OPERATIONS[op.getSelectedItemPosition()];adminPage=0;d.dismiss();render();sync.run();});
    }
    private void adminDetails(JSONObject row){
        if(busy||editing()||!adminFresh(adminOnline()))return;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        JSONObject diff=row.optJSONObject("changes");
        String[] names={"Descrição","Categoria","Cartão","Nome do integrante","Carteira","Valor","Tipo","Situação","Vencimento","Permissão","Limite mensal","Frequência","Estado","Ativo","Baixa automática","Fechamento","Dia do vencimento","Valor da meta"};
        for(int i=0;i<NativeAdminPolicy.FIELDS.length;i++){String field=NativeAdminPolicy.FIELDS[i];JSONObject v=diff.optJSONObject(field);if(v==null)continue;label(form,names[i],14,fg,true,5);label(form,"Anterior: "+(v.isNull("before")?"—":v.optString("before")),13,red,false,3);label(form,"Novo: "+(v.isNull("after")?"—":v.optString("after")),13,green,false,8);}
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Alterações registradas").setView(view).setPositiveButton("Fechar",null).create();entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();
    }
    private void inviteMember(){
        if(busy||editing()||!adminFresh(adminOnline()))return;
        final String code=NativeAdminPolicy.newInvite();
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Gerar convite?").setMessage("O código permite ingressar nesta família. Compartilhe apenas com a pessoa autorizada.").setNegativeButton("Cancelar",null).setPositiveButton("Gerar",null).create();entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONObject payload;try{payload=new JSONObject().put("action","invite").put("code",code);}catch(JSONException e){return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            adminSaver.save(payload,msg->{if(!dialog.isShowing())return;dialog.dismiss();if(msg!=null){Toast.makeText(a,"Convite não confirmado. Não compartilhe. Confira pela web antes de gerar outro.",Toast.LENGTH_LONG).show();return;}
                if(!available||!NativeAdminPolicy.admin(accountRole))return;
                entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Convite confirmado").setMessage(code+"\n\nCompartilhe somente com o integrante autorizado. O código não será guardado nesta tela após fechar.").setPositiveButton("Fechar",null).create();
                entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();});
        });
    }
    private void removeMember(JSONObject row){
        if(busy||editing()||!adminFresh(adminOnline())||identity==null||!NativeAdminPolicy.canRemove(accountRole,identity.optString("user"),row.optString("user_id"),row.optString("role")))return;
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Desvincular integrante?").setMessage(NativeReport.label(row.optString("label"),"Integrante")+" perderá o acesso ao grupo no servidor. Os lançamentos existentes não serão excluídos por esta operação.").setNegativeButton("Cancelar",null).setPositiveButton("Desvincular",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{JSONObject payload;try{payload=new JSONObject().put("action","remove").put("target",row.optString("user_id"));}catch(JSONException e){return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            adminSaver.save(payload,msg->{if(!dialog.isShowing())return;dialog.dismiss();Toast.makeText(a,msg==null?"Integrante desvinculado.":msg,Toast.LENGTH_LONG).show();});
        });
    }
    int requestedInboxPage(){return inboxOpen?inboxPage:0;}
    private void openInbox(){
        if(!available||busy||editing())return;
        historyOpen=false;recurringOpen=false;calendarOpen=false;goalsOpen=false;inboxOpen=true;inboxPage=0;render();sync.run();
    }
    private void inbox(LinearLayout p){
        label(p,"Central de notificações",23,fg,true,6);
        control(p,"Voltar",()->{inboxOpen=false;render();},false);control(p,"Atualizar avisos",sync,false);
        JSONObject data=identity==null?null:identity.optJSONObject("inbox");
        if(data==null||data.optInt("page",-1)!=inboxPage){label(p,"Página indisponível. Conecte-se para consultar.",14,muted,false,8);if(inboxPage>0)control(p,"Página anterior",()->moveInbox(inboxPage-1),false);return;}
        label(p,data.optInt("unread")+" não lidas • Página "+(inboxPage+1),17,fg,true,6);
        label(p,"Última consulta: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,BR).format(new Date(data.optLong("loaded"))),12,muted,false,5);
        if(data.optInt("unread")>0)control(p,"Marcar todas como lidas",()->new AlertDialog.Builder(a,dialogTheme()).setTitle("Marcar todos os avisos como lidos?").setMessage("A alteração também aparecerá na versão web.").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->readInbox(null)).show(),false);
        JSONArray items=data.optJSONArray("rows");if(items.length()==0)label(p,"Nenhuma notificação nesta página.",14,muted,false,8);
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);LinearLayout c=card(p,surface);boolean unread=item.isNull("read_at");
            label(c,(unread?"Nova • ":"Lida • ")+item.optString("title"),16,unread?blue:fg,true,5);
            label(c,item.optString("body"),14,fg,false,5);
            String stamp=item.optString("created_at");try{stamp=java.time.OffsetDateTime.parse(stamp).atZoneSameInstant(java.time.ZoneId.of("America/Sao_Paulo")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));}catch(Exception ignored){}
            label(c,stamp,12,muted,false,5);
            if(!item.isNull("delivery_result"))label(c,item.optString("delivery_result"),12,muted,false,5);
            if(unread)control(c,"Marcar como lida",()->readInbox(item.optString("id")),false);
        }
        if(inboxPage>0)control(p,"Página anterior",()->moveInbox(inboxPage-1),false);
        if(data.optBoolean("more"))control(p,"Próxima página",()->moveInbox(inboxPage+1),false);
    }
    private void moveInbox(int page){if(busy||page<0||page>3999)return;inboxPage=page;render();sync.run();}
    private void readInbox(String id){if(!available||busy)return;inboxReader.read(id,inboxPage,msg->{if(msg!=null)Toast.makeText(a,msg,Toast.LENGTH_LONG).show();});}
    private void receiptActions(LinearLayout c,JSONObject row){
        if(identity==null)return;
        boolean has=row.optBoolean("has_receipt")||!row.isNull("receipt_url");
        if(has)control(c,"Ver comprovante",()->{
            if(busy||!available)return;
            new AlertDialog.Builder(a,dialogTheme()).setTitle("Abrir comprovante privado?").setMessage("O arquivo será baixado mediante autorização e aberto no visualizador escolhido. Esse aplicativo pode manter uma cópia.").setNegativeButton("Cancelar",null).setPositiveButton("Abrir",(d,w)->receiptOperator.run(row.optString("id"),0,null,true,msg->{if(msg!=null)Toast.makeText(a,msg,Toast.LENGTH_LONG).show();})).show();
        },false);
        if(!row.isNull("edit_revision")&&NativeReceiptPolicy.canChange(accountRole,identity.optString("user"),row.optString("created_by",""),row.optString("status"),!row.isNull("card_reference_date")))control(c,has?"Substituir comprovante":"Anexar comprovante",()->receiptForm(row,has),false);
    }
    private void expensePaymentForm(JSONObject row,BigDecimal expected){
        if(!available||busy||editing()||identity==null)return;
        selectedReceipt=null;ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        label(form,row.optString("title"),16,fg,true,6);
        label(form,"Valor previsto: "+money(expected),14,fg,false,6);
        boolean adjust="admin".equals(accountRole)||("member".equals(accountRole)&&identity.optString("user").equals(row.optString("created_by"))&&!identity.optString("user").isEmpty());
        EditText amount=entryField(form,"Valor efetivamente pago (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);
        amount.setText(expected.toPlainString().replace('.',','));amount.setEnabled(adjust);
        label(form,adjust?"O ajuste afeta somente este lançamento. As próximas recorrências não mudam.":"Somente administrador ou autor pode corrigir o valor.",13,muted,false,8);
        receiptLabel=label(form,"Nenhum comprovante selecionado",13,muted,false,6);
        control(form,"Selecionar comprovante",()->{try{android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);intent.putExtra(android.content.Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/jpeg","image/png","image/webp"});a.startActivityForResult(intent,81);}catch(Exception ex){if(receiptLabel!=null)receiptLabel.setText("Seletor indisponível.");}},false);
        TextView error=label(form,"",13,red,true,5);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Registrar pagamento").setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar baixa",null).create();
        entryDialog.setOnDismissListener(d->{entryDialog=null;selectedReceipt=null;receiptLabel=null;});entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(busy)return;if(selectedReceipt==null){error.setText("Selecione o comprovante.");return;}
            BigDecimal actual;try{actual=NativeWalletPolicy.amount(amount.getText().toString());}catch(IllegalArgumentException ex){error.setText(ex.getMessage());return;}
            boolean changed=actual.compareTo(expected)!=0;if(changed&&!adjust){error.setText("Valor não autorizado.");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            expensePayment.run(row.optString("id"),row.optLong("edit_revision",-1),selectedReceipt,actual,changed,msg->{if(!dialog.isShowing())return;dialog.dismiss();Toast.makeText(a,msg==null?"Pagamento confirmado.":msg,Toast.LENGTH_LONG).show();});
        });
    }
    private void receiptForm(JSONObject row,boolean replacing){
        if(!available||busy||editing())return;
        selectedReceipt=null;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        label(form,row.optString("title"),16,fg,true,5);
        label(form,!row.isNull("card_reference_date")?"A substituição afeta os lançamentos liquidados da mesma fatura.":"O arquivo será associado sem alterar valor ou situação.",14,muted,false,6);
        label(form,"PDF, JPG, PNG ou WEBP até 10 MB. O arquivo anterior não será excluído automaticamente.",13,muted,false,8);
        receiptLabel=label(form,"Nenhum comprovante selecionado",13,muted,false,5);
        control(form,"Selecionar arquivo",()->{
            try{android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);intent.putExtra(android.content.Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/jpeg","image/png","image/webp"});a.startActivityForResult(intent,81);}
            catch(Exception ex){if(receiptLabel!=null)receiptLabel.setText("Seletor indisponível.");}
        },false);
        TextView error=label(form,"",13,red,true,5);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle(replacing?"Substituir comprovante":"Anexar comprovante").setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",null).create();
        entryDialog.setOnDismissListener(d->{entryDialog=null;selectedReceipt=null;receiptLabel=null;});entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(busy)return;if(selectedReceipt==null){error.setText("Selecione um arquivo.");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            receiptOperator.run(row.optString("id"),row.optLong("edit_revision",-1),selectedReceipt,false,msg->{if(!dialog.isShowing())return;dialog.dismiss();Toast.makeText(a,msg==null?"Comprovante confirmado.":msg,Toast.LENGTH_LONG).show();});
        });
    }
    private void openReports(){
        if(!available||busy||editing())return;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        LocalDate today=LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));
        Spinner period=entrySelect(form,"Período",new String[]{"Mês atual","Ano atual","Personalizado"});
        EditText from=entryField(form,"De (AAAA-MM-DD)",InputType.TYPE_CLASS_TEXT,10),until=entryField(form,"Até (AAAA-MM-DD)",InputType.TYPE_CLASS_TEXT,10);
        from.setText(today.withDayOfMonth(1).toString());until.setText(today.withDayOfMonth(today.lengthOfMonth()).toString());
        period.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
            if(pos==0){from.setText(today.withDayOfMonth(1).toString());until.setText(today.withDayOfMonth(today.lengthOfMonth()).toString());}
            if(pos==1){from.setText(today.withDayOfYear(1).toString());until.setText(today.withMonth(12).withDayOfMonth(31).toString());}
            from.setEnabled(pos==2);until.setEnabled(pos==2);
        }});
        Spinner scope=entrySelect(form,"Abrangência",new String[]{"Toda a família","Meus lançamentos","Autor pelo nome exato"});
        EditText author=entryField(form,"Nome exato do autor (se selecionado)",InputType.TYPE_CLASS_TEXT,200);
        Spinner format=entrySelect(form,"Formato",new String[]{"PDF","CSV (Excel)"});
        CheckBox detail=new CheckBox(a);detail.setText("Incluir lançamentos detalhados");detail.setTextColor(fg);detail.setChecked(true);add(form,detail,6);
        label(form,"PDF inclui resumo por mês, categoria, carteira e autor. CSV detalhado contém os lançamentos; desmarque para exportar os totais agrupados. Os arquivos usam vencimento, não saldo bancário.",13,muted,false,8);
        label(form,"Requer internet. Até um ano e 5.000 lançamentos por relatório. O arquivo contém informações financeiras: compartilhe somente com destinatários autorizados.",13,muted,false,8);
        TextView error=label(form,"",13,red,true,5);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Exportar relatório financeiro").setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Gerar e compartilhar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(busy)return;
            NativeReport.Criteria criteria;
            try{criteria=new NativeReport.Criteria(from.getText().toString().trim(),until.getText().toString().trim(),new String[]{"family","me","author"}[scope.getSelectedItemPosition()],author.getText().toString(),format.getSelectedItemPosition()==0?"pdf":"csv",detail.isChecked());}
            catch(Exception e){error.setText(e instanceof IllegalArgumentException?e.getMessage():"Informe datas válidas (AAAA-MM-DD).");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);error.setText("Consultando o período e preparando o arquivo…");
            reportExporter.export(criteria,msg->{if(!dialog.isShowing())return;if(msg==null){dialog.dismiss();}else{error.setText(msg);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
        });
    }
    JSONObject requestedHistory(){
        if(!available||!historyOpen)return null;
        try{return new JSONObject().put("term",historyTerm).put("type",historyType).put("status",historyStatus).put("page",historyPage);}catch(JSONException e){return null;}
    }
    private void openHistory(){
        if(!available||busy||editing())return;
        if(detail!=null){detail.dismiss();detail=null;}
        recurringOpen=false;calendarOpen=false;goalsOpen=false;historyOpen=true;
        JSONObject cached=identity==null?null:identity.optJSONObject("history");
        if(cached!=null){historyTerm=cached.optString("term");historyType=cached.optString("type","all");historyStatus=cached.optString("status","all");historyPage=cached.optInt("page");}
        else{historyTerm="";historyType="all";historyStatus="all";historyPage=0;}
        render();sync.run();
    }
    private void historyPage(int page){
        if(busy||editing()||page<0||page>NativeHistoryPolicy.MAX_PAGE)return;
        historyPage=page;render();sync.run();
    }
    private void historyFilters(){
        if(!available||busy||editing())return;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        EditText term=entryField(form,"Descrição, categoria, carteira, autor ou valor",InputType.TYPE_CLASS_TEXT,200);term.setText(historyTerm);
        String[] types={"all","income","expense"},statuses={"all","paid","pending"};
        Spinner type=entrySelect(form,"Tipo",new String[]{"Todos","Receitas","Despesas"}),status=entrySelect(form,"Situação",new String[]{"Todos","Liquidados","Pendentes"});
        type.setSelection(Arrays.asList(types).indexOf(historyType));status.setSelection(Arrays.asList(statuses).indexOf(historyStatus));
        label(form,"Ex.: Internet, Alimentação, nome do integrante ou R$ 119,90. A pesquisa consulta todos os meses.",13,muted,false,8);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Filtros do histórico").setView(view).setNegativeButton("Cancelar",null).setNeutralButton("Limpar",null).setPositiveButton("Pesquisar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{term.setText("");type.setSelection(0);status.setSelection(0);});
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(busy)return;historyTerm=NativeHistoryPolicy.term(term.getText().toString());historyType=types[type.getSelectedItemPosition()];historyStatus=statuses[status.getSelectedItemPosition()];historyPage=0;dialog.dismiss();render();sync.run();});
    }
    private boolean historyMatches(JSONObject snapshot){
        return snapshot!=null&&historyPage==snapshot.optInt("page",-1)&&historyTerm.equals(snapshot.optString("term"))&&historyType.equals(snapshot.optString("type"))&&historyStatus.equals(snapshot.optString("status"));
    }
    private void history(LinearLayout p){
        label(p,"Histórico de lançamentos",23,fg,true,6);
        label(p,"Pesquisa familiar em todos os períodos • 50 registros por página",13,muted,false,8);
        control(p,"Voltar",()->{historyOpen=false;render();},false);
        control(p,"Pesquisar e filtrar",this::historyFilters,true);
        String type="income".equals(historyType)?"Receitas":"expense".equals(historyType)?"Despesas":"Todos os tipos";
        String status="paid".equals(historyStatus)?"Liquidados":"pending".equals(historyStatus)?"Pendentes":"Todas as situações";
        label(p,(historyTerm.isEmpty()?"Sem termo":historyTerm)+" • "+type+" • "+status,13,fg,false,6);
        control(p,"Atualizar resultados",sync,false);
        JSONObject snapshot=identity==null?null:identity.optJSONObject("history");
        if(!historyMatches(snapshot)){label(p,"Resultados ainda não disponíveis. Conecte-se e atualize; a pesquisa usa a função existente da Fase 16.",14,muted,false,8);if(historyPage>0)control(p,"Página anterior",()->historyPage(historyPage-1),false);return;}
        JSONArray data=snapshot.optJSONArray("rows");
        label(p,"Consulta: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,BR).format(new Date(snapshot.optLong("loaded"))),12,muted,false,5);
        label(p,data.length()+" lançamento(s) nesta página • Página "+(historyPage+1),14,fg,true,6);
        if(data.length()==0)label(p,"Nenhum lançamento encontrado.",15,muted,false,8);
        for(int i=0;i<data.length();i++){
            JSONObject item=data.optJSONObject(i);LinearLayout c=card(p,surface);
            String kind="income".equals(item.optString("type"))?"Receita":"expense".equals(item.optString("type"))?"Despesa":item.optString("type");
            String situation="paid".equals(item.optString("status"))?"Liquidado":"pending".equals(item.optString("status"))?"Pendente":item.optString("status");
            label(c,item.optString("title","Lançamento"),17,fg,true,5);
            label(c,money(decimal(item,"amount"))+" • "+kind,16,"income".equals(item.optString("type"))?green:red,true,5);
            label(c,(item.isNull("due_date")?"Sem vencimento":date(item.optString("due_date")))+" • "+situation,13,fg,false,5);
            label(c,(item.isNull("category_name")?"Sem categoria":item.optString("category_name"))+" • "+(item.isNull("wallet_name")?"Sem carteira":item.optString("wallet_name")),13,muted,false,5);
            if(!item.isNull("created_by_name"))label(c,"Autor: "+item.optString("created_by_name"),13,muted,false,5);
            if(!item.isNull("recurrence_id"))label(c,"Despesa recorrente",12,muted,false,4);
            if(!item.isNull("installment_info"))label(c,item.optString("installment_info"),12,muted,false,4);
            receiptActions(c,item);
            if(!item.isNull("due_date"))control(c,"Ver no calendário",()->openHistoryDate(item.optString("due_date")),false);
        }
        if(historyPage>0)control(p,"Página anterior",()->historyPage(historyPage-1),false);
        if(snapshot.optBoolean("more"))control(p,"Próxima página",()->historyPage(historyPage+1),false);
        label(p,"Edição e exclusão de lançamentos continuam nas telas já suportadas. Comprovantes exigem conexão.",12,muted,false,8);
    }
    private void openHistoryDate(String value){
        if(busy||editing())return;
        try{
            LocalDate day=LocalDate.parse(value);java.time.YearMonth ym=NativeCalendar.month(java.time.YearMonth.from(day).toString());
            historyOpen=false;recurringOpen=false;goalsOpen=false;calendarOpen=true;calendarDay=day;calendarMonth=ym;calendarKind="all";calendarStatus="all";calendarWallet=null;calendarCategory=null;render();sync.run();
        }catch(Exception e){Toast.makeText(a,"Data fora do calendário suportado.",Toast.LENGTH_SHORT).show();}
    }
    int requestedRecurringPage(){return recurringOpen&&available?recurringPage:-1;}
    private void openRecurring(){
        if(!available||busy||editing())return;
        calendarOpen=false;goalsOpen=false;recurringOpen=true;recurringPage=0;render();sync.run();
    }
    private void changeRecurringPage(int page){
        if(busy||editing()||page<0||page>399)return;recurringPage=page;render();sync.run();
    }
    private void recurring(LinearLayout p){
        label(p,"Despesas recorrentes",23,fg,true,5);
        label(p,"O servidor gera as ocorrências até 45 dias à frente. Alterações exigem internet; a lista mostra a última consulta.",13,muted,false,10);
        control(p,"Voltar",()->{recurringOpen=false;render();},false);
        control(p,"Atualizar recorrências",sync,false);
        JSONObject data=identity==null?null:identity.optJSONObject("recurring");
        boolean admin=NativeRecurringPolicy.manages(accountRole);
        if(data==null||data.optInt("page",-1)!=recurringPage){label(p,"Página ainda não consultada. Conecte-se e atualize.",14,muted,false,8);return;}
        label(p,"Consulta: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,BR).format(new Date(data.optLong("loaded"))),12,muted,false,6);
        if(admin)control(p,"+ Nova despesa recorrente",()->openRecurringForm(null),true);
        else label(p,"Somente administradores podem gerenciar as séries.",13,muted,false,6);
        JSONArray rows=data.optJSONArray("rows");
        if(rows.length()==0)label(p,"Nenhuma recorrência nesta página.",14,muted,false,8);
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);LinearLayout c=card(p,surface);String state=r.optString("state");
            label(c,r.optString("title"),17,fg,true,5);label(c,money(decimal(r,"amount"))+" • "+NativeRecurringPolicy.label(r.optString("frequency")),16,red,true,5);
            label(c,("active".equals(state)?"Ativa":"paused".equals(state)?"Pausada":"Encerrada")+" • "+r.optString("category_name")+" • "+r.optString("wallet_name"),13,muted,false,5);
            label(c,"Início: "+date(r.optString("first_due"))+" • Término: "+(r.isNull("end_date")?"Sem término":date(r.optString("end_date"))),13,fg,false,5);
            if(r.optBoolean("auto_debit"))label(c,"Baixa automática no ERP (não é pagamento bancário)",12,muted,false,6);
            if(admin){
                if(!"ended".equals(state)){
                    control(c,"Editar",()->openRecurringForm(r),false);
                    control(c,"paused".equals(state)?"Retomar":"Pausar",()->recurringState(r,"paused".equals(state)?"resume":"pause",false),false);
                    control(c,"Encerrar",()->recurringState(r,"end",false),false);
                }
                control(c,"ended".equals(state)?"Excluir pendentes futuros":"Encerrar e excluir pendentes futuros",()->recurringState(r,"end",true),false);
            }
        }
        label(p,"Página "+(recurringPage+1),13,muted,true,4);
        if(recurringPage>0)control(p,"Página anterior",()->changeRecurringPage(recurringPage-1),false);
        if(data.optBoolean("more"))control(p,"Próxima página",()->changeRecurringPage(recurringPage+1),false);
    }
    private void recurringDialog(String title,ScrollView view,TextView error,java.util.concurrent.Callable<JSONObject> data){
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle(title).setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONObject payload;try{payload=data.call();}catch(Exception ex){error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Confira os dados.");return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            recurringSaver.save(payload,result->{if(!dialog.isShowing())return;if(result==null){dialog.dismiss();Toast.makeText(a,"Recorrência confirmada pelo servidor.",Toast.LENGTH_SHORT).show();}
                else{error.setText(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}});
        });
    }
    private void openRecurringForm(JSONObject existing){
        if(!available||busy||editing()||!NativeRecurringPolicy.manages(accountRole))return;
        if(existing!=null&&"ended".equals(existing.optString("state")))return;
        final String id=existing==null?UUID.randomUUID().toString():existing.optString("id");
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        EditText title=entryField(form,"Descrição",InputType.TYPE_CLASS_TEXT,160),category=entryField(form,"Categoria",InputType.TYPE_CLASS_TEXT,100);
        EditText amount=entryField(form,"Valor por ocorrência (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);
        Spinner wallet=entrySelect(form,"Carteira",NativeRecurringPolicy.WALLETS),freq=entrySelect(form,"Frequência",NativeRecurringPolicy.LABELS);
        LocalDate today=LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));
        EditText first=entryField(form,"Primeiro vencimento (AAAA-MM-DD)",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_DATE,10);
        EditText end=entryField(form,"Término opcional (AAAA-MM-DD)",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_DATE,10);
        first.setText(today.toString());end.setHint("Sem término");
        CheckBox auto=new CheckBox(a);auto.setText("Baixa automática somente no ERP");auto.setTextColor(fg);add(form,auto,4);
        CheckBox confirmAuto=new CheckBox(a);confirmAuto.setText("Entendo que isso não realiza pagamento no banco");confirmAuto.setTextColor(fg);add(form,confirmAuto,4);
        CheckBox update=new CheckBox(a);update.setText("Atualizar pendentes futuros (substitui edições individuais)");update.setTextColor(fg);update.setVisibility(existing==null?View.GONE:View.VISIBLE);add(form,update,4);
        if(existing!=null){
            title.setText(existing.optString("title"));category.setText(existing.optString("category_name"));amount.setText(existing.optString("amount"));
            wallet.setSelection(Arrays.asList(NativeRecurringPolicy.WALLETS).indexOf(existing.optString("wallet_name")));freq.setSelection(Arrays.asList(NativeRecurringPolicy.FREQUENCIES).indexOf(existing.optString("frequency")));
            first.setText(existing.optString("first_due"));end.setText(existing.isNull("end_date")?"":existing.optString("end_date"));auto.setChecked(existing.optBoolean("auto_debit"));
            first.setEnabled(false);end.setEnabled(false);freq.setEnabled(false);
            label(form,"Para mudar a agenda, encerre a série e crie outra.",12,muted,false,5);
        }
        TextView error=label(form,"",13,red,true,4);
        recurringDialog(existing==null?"Nova recorrência":"Editar recorrência",view,error,()->{
            String f=NativeRecurringPolicy.FREQUENCIES[freq.getSelectedItemPosition()];
            LocalDate start=NativeRecurringPolicy.date(first.getText().toString().trim()),until=end.getText().toString().trim().isEmpty()?null:NativeRecurringPolicy.date(end.getText().toString().trim());
            NativeRecurringPolicy.schedule(f,start,until,LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")),existing==null);
            if(auto.isChecked()&&!confirmAuto.isChecked())throw new IllegalArgumentException("Confirme que a baixa automática não paga no banco.");
            return new JSONObject().put("_kind","save").put("p_id",id).put("p_revision",existing==null?JSONObject.NULL:existing.getLong("revision"))
                .put("p_title",NativeRecurringPolicy.text(title.getText().toString(),160)).put("p_category",NativeRecurringPolicy.text(category.getText().toString(),100))
                .put("p_amount",NativeWalletPolicy.amount(amount.getText().toString()).toPlainString()).put("p_wallet",NativeRecurringPolicy.WALLETS[wallet.getSelectedItemPosition()])
                .put("p_frequency",f).put("p_first",start.toString()).put("p_end",until==null?JSONObject.NULL:until.toString()).put("p_auto",auto.isChecked()).put("p_update_future",existing!=null&&update.isChecked());
        });
    }
    private void recurringState(JSONObject item,String action,boolean remove){
        if(!available||busy||editing()||!NativeRecurringPolicy.manages(accountRole)||!NativeRecurringPolicy.action(item.optString("state"),action,remove))return;
        String question=remove?"Excluir somente os pendentes desta série com vencimento a partir de hoje? Pagos e vencidos serão preservados.": "pause".equals(action)?"Pausar novas gerações? Lançamentos existentes permanecem.":"resume".equals(action)?"Retomar? Datas não geradas que já passaram serão ignoradas.":"Encerrar a geração? Lançamentos existentes permanecem.";
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);label(form,question,15,fg,false,8);label(form,item.optString("title"),16,fg,true,8);
        TextView error=label(form,"",13,red,true,4);
        recurringDialog("Confirmar alteração da série",view,error,()->new JSONObject().put("_kind","state").put("p_id",item.getString("id")).put("p_revision",item.getLong("revision")).put("p_action",action).put("p_remove_future",remove));
    }
    private void openReminderPreferences(JSONObject pref){
        if(!available||busy||editing()||pref==null)return;
        ScrollView view=new ScrollView(a);LinearLayout form=column();pad(form,16);view.addView(form);
        String[] keys={"due5","due3","due0","overdue","invoices"};
        String[] names={"5 dias antes","3 dias antes","No dia do vencimento","Um dia após o vencimento","Incluir faturas de cartão"};
        CheckBox[] checks=new CheckBox[keys.length];
        for(int i=0;i<keys.length;i++){CheckBox box=new CheckBox(a);box.setText(names[i]);box.setTextColor(fg);box.setChecked(pref.optBoolean(keys[i]));add(form,box,4);checks[i]=box;}
        String[] hours=new String[24];for(int i=0;i<24;i++)hours[i]=String.format(BR,"%02d:00",i);
        Spinner hour=entrySelect(form,"Horário preferencial (Brasília)",hours);hour.setSelection(pref.optInt("reminder_hour",8));
        label(form,"As mudanças também afetam os lembretes da web. E-mail, Telegram e demais preferências não serão modificados.",13,muted,false,8);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle("Preferências de lembretes").setView(view).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);entryDialog.show();AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONObject payload;
            try{JSONObject value=new JSONObject();for(int i=0;i<keys.length;i++)value.put(keys[i],checks[i].isChecked());value.put("reminder_hour",hour.getSelectedItemPosition());
                payload=new JSONObject().put("p_expected",pref).put("p_value",value);
            }catch(JSONException ex){return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);
            reminderSaver.save(payload,result->{if(!dialog.isShowing())return;dialog.dismiss();Toast.makeText(a,result==null?"Preferências sincronizadas.":result,Toast.LENGTH_LONG).show();});
        });
    }
    private void updateQueueLine(){
        if(queueLine==null)return;
        queueLine.setVisibility(available&&outbox.length()>0?View.VISIBLE:View.GONE);
        queueLine.setText(outbox.length()+" aguardando sincronização • Ver fila");
    }
    private void showQueue(){
        if(!available)return;
        if(detail!=null)detail.dismiss();
        ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        label(p,"Os totais mostram somente dados confirmados. Alterações e exclusões pendentes não modificam o saldo até a confirmação.",14,muted,false,12);
        for(int i=0;i<outbox.length();i++){
            JSONObject item=outbox.optJSONObject(i);if(item==null)continue;JSONObject x=item.optJSONObject("payload");if(x==null)continue;
            String kind=item.optString("kind","create");boolean mutation="mutation".equals(kind);
            if("goal".equals(kind)){LinearLayout c=card(p,surface);String action=x.optString("p_action");String heading="move".equals(action)?("deposit".equals(x.optString("p_kind"))?"Guardar dinheiro":"Resgatar dinheiro"):"archive".equals(action)?(x.optBoolean("p_archived")?"Arquivar":"Reativar"):"Salvar meta";label(c,heading+" • "+item.optString("label"),16,fg,true,5);if("move".equals(action))label(c,money(decimal(x,"p_amount"))+" • "+x.optString("p_wallet"),14,fg,false,5);label(c,item.optString("error","Aguardando confirmação do servidor"),13,blue,false,5);if(NativeMutationPolicy.terminal(item.optString("result")))control(c,"Descartar operação",()->confirmDiscard(x.optString("p_operation")),false);continue;}
            if("purchase".equals(kind)||"payment".equals(kind)){LinearLayout c=card(p,surface);label(c,"purchase".equals(kind)?"Compra • "+x.optString("p_title"):"Pagamento de fatura • "+date(x.optString("p_due")),16,fg,true,5);label(c,money(decimal(x,"p_amount"))+("purchase".equals(kind)?" por parcela • "+x.optInt("p_count")+"x":""),14,fg,false,5);label(c,item.optString("error","Aguardando confirmação do servidor"),13,blue,false,5);if(NativeMutationPolicy.terminal(item.optString("result")))control(c,"Descartar operação",()->confirmDiscard(x.optString("p_operation")),false);continue;}
            if("card".equals(kind)){LinearLayout c=card(p,surface);label(c,"Cartão • "+x.optString("p_bank")+" · "+x.optString("p_name"),16,fg,true,5);label(c,item.optString("error","Aguardando confirmação do servidor"),13,blue,false,5);if(NativeMutationPolicy.terminal(item.optString("result")))control(c,"Descartar operação",()->confirmDiscard(x.optString("p_operation")),false);continue;}
            if("transfer".equals(kind)||"reverse".equals(kind)){LinearLayout c=card(p,surface);label(c,"transfer".equals(kind)?"Transferência • "+x.optString("p_source")+" → "+x.optString("p_destination"):"Estorno de transferência",16,fg,true,5);if("transfer".equals(kind))label(c,money(decimal(x,"p_amount")),16,fg,true,4);label(c,item.optString("error","Aguardando confirmação do servidor"),13,blue,false,0);continue;}
            LinearLayout c=card(p,surface);label(c,mutation?("delete".equals(x.optString("p_action"))?"Excluir • ":"Editar • ")+item.optString("label"):x.optString("p_title"),16,fg,true,4);
            if(!mutation)label(c,(x.optString("p_type").equals("income")?"Receita":"Despesa")+" • "+date(x.optString("p_due"))+" • "+x.optString("p_wallet"),13,muted,false,4);
            else if("edit".equals(x.optString("p_action")))label(c,"Nova descrição: "+x.optString("p_title")+" • "+date(x.optString("p_date")),13,muted,false,4);
            try{label(c,money(new BigDecimal(x.optString("p_amount"))),16,fg,true,4);}catch(Exception ignored){}
            label(c,item.optString("error","Aguardando confirmação do servidor"),13,blue,false,0);
            if(NativeMutationPolicy.terminal(item.optString("result")))control(c,"Descartar operação",()->confirmDiscard(x.optString("p_operation")),false);
        }
        detail=new AlertDialog.Builder(a,dialogTheme()).setTitle("Fila de sincronização").setView(s).setNegativeButton("Fechar",null).setPositiveButton("Sincronizar",(d,w)->sync.run()).create();detail.show();
    }
    private void confirmDiscard(String operation){
        if(busy||!available)return;if(detail!=null)detail.dismiss();
        detail=new AlertDialog.Builder(a,dialogTheme()).setTitle("Descartar alteração recusada?").setMessage("Somente a operação local será removida. O lançamento do servidor não será alterado.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Descartar",(d,w)->discarder.discard(operation,result->{if(result!=null)Toast.makeText(a,result,Toast.LENGTH_LONG).show();})).create();detail.show();
    }
    private int dialogTheme(){return dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert;}
    private EditText entryField(LinearLayout p,String title,int type,int max){
        label(p,title,13,fg,true,3);EditText e=new EditText(a);e.setSingleLine(true);e.setInputType(type);e.setTextColor(fg);e.setHintTextColor(muted);e.setBackground(shape(surface,12,true));pad(e,12);e.setSaveEnabled(false);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});add(p,e,10);return e;
    }
    private Spinner entrySelect(LinearLayout p,String title,String[] options){
        label(p,title,13,fg,true,3);Spinner s=new Spinner(a);s.setContentDescription(title);s.setMinimumHeight(dp(48));s.setBackground(shape(surface,12,true));
        ArrayAdapter<String> ad=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,options){
            @Override public View getView(int pos,View v,android.view.ViewGroup parent){TextView t=(TextView)super.getView(pos,v,parent);t.setTextColor(fg);pad(t,10);return t;}
            @Override public View getDropDownView(int pos,View v,android.view.ViewGroup parent){TextView t=(TextView)super.getDropDownView(pos,v,parent);t.setTextColor(fg);t.setBackgroundColor(surface);return t;}
        };ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(ad);add(p,s,10);return s;
    }
    private void openEntry(){openEntry(null);}
    private void openEntry(JSONObject existing){
        if(!available||editing())return;
        boolean editingExisting=existing!=null;
        if(editingExisting&&(identity==null||!NativeMutation.allowed(identity,existing,"edit")||NativeMutation.pending(outbox,existing.optString("id"))))return;
        if(busy){Toast.makeText(a,"Aguarde a sincronização.",Toast.LENGTH_SHORT).show();return;}
        ScrollView s=new ScrollView(a);LinearLayout p=column();pad(p,16);s.addView(p);
        label(p,"Lançamento avulso • salvo localmente antes do envio",14,muted,false,12);
        Spinner type=entrySelect(p,"Tipo",new String[]{"Despesa","Receita"});
        EditText title=entryField(p,"Descrição",InputType.TYPE_CLASS_TEXT,160);title.setHint("Ex.: Supermercado");
        EditText amount=entryField(p,"Valor (R$)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL,14);amount.setHint("0,00");
        EditText category=entryField(p,"Categoria (opcional)",InputType.TYPE_CLASS_TEXT,100);category.setHint("Ex.: Alimentação");
        Spinner wallet=entrySelect(p,"Carteira",new String[]{"Conta Principal","Vale Alimentação"});
        Spinner situation=entrySelect(p,"Situação financeira",new String[]{"Pendente","Liquidado"});
        final LocalDate[] due={LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))};
        if(editingExisting){
            try{due[0]=LocalDate.parse(existing.optString("due_date"));}catch(Exception ex){Toast.makeText(a,"Data inválida. Sincronize novamente.",Toast.LENGTH_SHORT).show();return;}
            type.setSelection("income".equals(existing.optString("type"))?1:0);type.setEnabled(false);
            situation.setSelection("paid".equals(existing.optString("status"))?1:0);situation.setEnabled(false);
            title.setText(existing.optString("title"));amount.setText(existing.optString("amount"));category.setText(existing.optString("category_name"));wallet.setSelection("Vale Alimentação".equals(existing.optString("wallet_name"))?1:0);
        }
        TextView dateButton=control(p,"Vencimento: "+date(due[0].toString()),()->{},false);
        dateButton.setOnClickListener(v->{
            android.app.DatePickerDialog picker=new android.app.DatePickerDialog(a,(view,y,m,d)->{due[0]=LocalDate.of(y,m+1,d);dateButton.setText("Vencimento: "+date(due[0].toString()));},due[0].getYear(),due[0].getMonthValue()-1,due[0].getDayOfMonth());
            picker.show();
        });
        TextView error=label(p,"",13,red,true,4);
        entryDialog=new AlertDialog.Builder(a,dialogTheme()).setTitle(editingExisting?"Editar lançamento":"Novo lançamento").setView(s).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",null).create();
        entryDialog.setOnDismissListener(d->entryDialog=null);
        entryDialog.show();
        final AlertDialog dialog=entryDialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            NativeDraft draft;
            try{draft=new NativeDraft(type.getSelectedItemPosition()==0?"expense":"income",situation.getSelectedItemPosition()==0?"pending":"paid",due[0].toString(),amount.getText().toString(),title.getText().toString(),category.getText().toString(),wallet.getSelectedItem().toString());}
            catch(IllegalArgumentException e){error.setText(e.getMessage());return;}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);dialog.setCancelable(false);error.setText("Gravando de forma protegida…");
            java.util.function.Consumer<String> callback=result->{
                if(!dialog.isShowing())return;
                if(result==null){dialog.dismiss();Toast.makeText(a,"Lançamento salvo. Envio automático quando houver conexão.",Toast.LENGTH_LONG).show();}
                else{error.setText(result);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);}
            };
            if(editingExisting)mutationSaver.save(existing.optString("id"),existing.optLong("edit_revision",-1),"edit",draft,callback);else saver.save(draft,callback);
        });
    }
    private final class TabIcon extends View{
        private final int kind;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private int tint;
        TabIcon(Context c,int kind){super(c);this.kind=kind;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void setTint(int color){tint=color;invalidate();}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);paint.setColor(tint);paint.setStrokeWidth(1.9f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
            if(kind==0){Path p=new Path();p.moveTo(3,11);p.lineTo(12,3);p.lineTo(21,11);p.lineTo(19,11);p.lineTo(19,21);p.lineTo(14,21);p.lineTo(14,15);p.lineTo(10,15);p.lineTo(10,21);p.lineTo(5,21);p.lineTo(5,11);p.close();canvas.drawPath(p,paint);}
            else if(kind==1){for(int y=5;y<=19;y+=7){canvas.drawCircle(4,y,1,paint);canvas.drawLine(8,y,21,y,paint);}}
            else if(kind==2){canvas.drawRoundRect(3,5,21,19,3,3,paint);canvas.drawLine(3,10,21,10,paint);canvas.drawLine(6,15,10,15,paint);}
            else if(kind==3){canvas.drawLine(3,21,21,21,paint);canvas.drawLine(6,17,6,10,paint);canvas.drawLine(12,17,12,4,paint);canvas.drawLine(18,17,18,7,paint);}
            else{for(int y=6;y<=18;y+=6)canvas.drawLine(4,y,20,y,paint);}canvas.restore();}
    }
}
