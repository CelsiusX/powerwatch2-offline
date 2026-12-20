package cz.powerwatch.offline;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class MainActivity extends Activity {
    private static final UUID SERVICE = UUID.fromString("00002760-08c2-11e1-9073-0e8ac72e1011");
    private static final UUID WRITE = UUID.fromString("00002760-08c2-11e1-9073-0e8ac72e0011");
    private static final UUID DATA = UUID.fromString("00002760-08c2-11e1-9073-0e8ac72e0012");
    private static final UUID EVENT = UUID.fromString("00002760-08c2-11e1-9073-0e8ac72e0013");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final int PERMISSIONS=100, ENABLE_BT=101;
    private static final int BG=0xff10161c, CARD=0xff1a252e, TEXT=0xffeff5f5, MUTED=0xffa4b8c2,
            ACCENT=0xff65dfc4, WARNING=0xffffc979, ERROR=0xffff9292;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Protocol.Receiver receiver = new Protocol.Receiver();
    private final LinkedHashMap<String,BluetoothDevice> found = new LinkedHashMap<>();
    private final StringBuilder log = new StringBuilder();
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private ScanCallback activeScan;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar,dataChar,eventChar;
    private AlertDialog choice;
    private Runnable timer;
    private TextView clock,date,zone,deviceLabel,watchInfo,statusTitle,statusDetail,lastSync,logText;
    private Button syncButton,cancelButton,logButton,copyLogButton,manualButton,languageButton,hourButton,unitsButton;
    private RadioButton watchZoneButton,phoneZoneButton;
    private boolean english,useWatchZone,sessionUseWatchZone,legacyRead,readCommandStarted;
    private LinearLayout logPanel;
    private ProgressBar progress;
    private boolean busy, destroyed, timeConfirmed, setAttempted;
    private enum State { IDLE, SCAN, CHOOSE, CONNECT, DISCOVER, ENABLE_DATA, ENABLE_EVENT, COMMAND, ACK_DELAY, ACK, QUIET }
    private enum Phase { READ_BEFORE, SET, READ_AFTER }
    private State state=State.IDLE;
    private Phase phase=Phase.READ_BEFORE;
    private boolean writeDone, watchAck, controlAckWriting, controlAckPending, havePreviousAck;
    private int ackResends, verificationRetries;
    private static final long SESSION_COOLDOWN_MS=15000L;
    private byte[] response;
    private Protocol.Settings prior, verified, displayedWatch;
    private String currentTitle="Připraveno",currentDetail="Zapni Bluetooth, měj hodinky poblíž a klepni na synchronizaci.";
    private int currentColor=TEXT;
    private long sentSeconds;
    private int sentOffset,sentHourFormat,sentUnits;
    private int hourChoice=1,unitsChoice=1,sessionHourChoice=1,sessionUnitsChoice=1;
    private String selectedName="POWERWATCH 2", selectedAddress="";
    private final Runnable tick=new Runnable() { @Override public void run() { if (destroyed) return; updateClock(); main.postDelayed(this,1000); } };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        BluetoothManager bm=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        adapter=bm==null?null:bm.getAdapter();
        english=getPreferences(MODE_PRIVATE).getBoolean("english",!Locale.getDefault().getLanguage().equals("cs"));
        useWatchZone=getPreferences(MODE_PRIVATE).getBoolean("watchZone",true);
        hourChoice=Protocol.normalizedChoice(getPreferences(MODE_PRIVATE).getInt("hourChoice",1));
        unitsChoice=Protocol.normalizedChoice(getPreferences(MODE_PRIVATE).getInt("unitsChoice",1));
        buildUi();
        main.post(tick);
    }

    private int dp(float v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color,float radius) { GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d; }
    private TextView label(String t,float size,int color,boolean bold) {
        TextView v=new TextView(this);v.setText(tr(t));v.setTextSize(size);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
    }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l; }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout l=column();l.setBackground(shape(CARD,20));l.setPadding(dp(20),dp(18),dp(20),dp(18));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(14);parent.addView(l,lp);return l;
    }
    private void gap(LinearLayout parent,int n) { View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(n))); }
    private Button button(String textValue,boolean primary) {
        Button b=new Button(this);b.setText(tr(textValue));b.setTextSize(15);b.setAllCaps(false);b.setTextColor(primary?BG:TEXT);
        b.setTypeface(Typeface.create("sans-serif-medium",0));b.setMinHeight(dp(52));b.setPadding(dp(12),0,dp(12),0);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),shape(primary?ACCENT:0xff31404b,14),null));return b;
    }
    private void buildUi() {
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setBackgroundColor(BG);
        LinearLayout root=column();root.setPadding(dp(20),dp(22),dp(20),dp(22));scroll.addView(root,new ScrollView.LayoutParams(-1,-2));
        scroll.setOnApplyWindowInsetsListener((v,insets)-> {
            int top,bottom,left,right;
            if(Build.VERSION.SDK_INT>=30) { android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());top=a.top;bottom=a.bottom;left=a.left;right=a.right; }
            else {top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();left=insets.getSystemWindowInsetLeft();right=insets.getSystemWindowInsetRight();}
            if(Build.VERSION.SDK_INT>=35) v.setPadding(left,top,right,bottom); else v.setPadding(0,0,0,0); return insets;
        });
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);root.addView(header);
        TextView title=label("PowerWatch 2",27,TEXT,true);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        languageButton=button(english?"Čeština":"English",false);languageButton.setTextSize(13);header.addView(languageButton,new LinearLayout.LayoutParams(-2,dp(42)));
        languageButton.setOnClickListener(v->{if(busy)return;english=!english;getPreferences(MODE_PRIVATE).edit().putBoolean("english",english).apply();buildUi();});
        root.addView(label("Offline synchronizace času",15,MUTED,false));
        LinearLayout timeCard=card(root);timeCard.addView(label("ČAS TELEFONU",12,ACCENT,true));gap(timeCard,8);
        clock=label("--:--:--",49,TEXT,true);clock.setTypeface(Typeface.create("sans-serif-light",0));timeCard.addView(clock);
        date=label("",17,TEXT,false);timeCard.addView(date);gap(timeCard,7);zone=label("",14,MUTED,false);timeCard.addView(zone);
        LinearLayout targetCard=card(root);targetCard.addView(label("HODINKY",12,MUTED,true));gap(targetCard,7);
        deviceLabel=label(selectedAddress.isEmpty()?"PowerWatch 2 • čeká na spojení":selectedName+"\n"+selectedAddress,17,TEXT,true);targetCard.addView(deviceLabel);gap(targetCard,6);
        watchInfo=label("",14,MUTED,false);targetCard.addView(watchInfo);refreshWatchInfo();gap(targetCard,12);
        targetCard.addView(label("ČASOVÉ PÁSMO",12,ACCENT,true));
        RadioGroup radios=new RadioGroup(this);radios.setOrientation(RadioGroup.VERTICAL);
        watchZoneButton=new RadioButton(this);watchZoneButton.setId(View.generateViewId());watchZoneButton.setText(tr("Podle hodinek (zachovat pásmo)"));watchZoneButton.setTextColor(TEXT);radios.addView(watchZoneButton);
        phoneZoneButton=new RadioButton(this);phoneZoneButton.setId(View.generateViewId());phoneZoneButton.setText(tr("Podle telefonu (včetně letního času)"));phoneZoneButton.setTextColor(TEXT);radios.addView(phoneZoneButton);
        radios.check(useWatchZone?watchZoneButton.getId():phoneZoneButton.getId());targetCard.addView(radios);
        radios.setOnCheckedChangeListener((g,id)->{useWatchZone=id==watchZoneButton.getId();getPreferences(MODE_PRIVATE).edit().putBoolean("watchZone",useWatchZone).apply();});
        gap(targetCard,10);
        targetCard.addView(label("FORMÁT ČASU A JEDNOTKY",12,ACCENT,true));gap(targetCard,4);
        LinearLayout formats=new LinearLayout(this);formats.setOrientation(LinearLayout.HORIZONTAL);targetCard.addView(formats);
        hourButton=button("",false);hourButton.setTextSize(14);formats.addView(hourButton,new LinearLayout.LayoutParams(0,dp(54),1));
        LinearLayout.LayoutParams unitsParams=new LinearLayout.LayoutParams(0,dp(54),1);unitsParams.leftMargin=dp(8);
        unitsButton=button("",false);unitsButton.setTextSize(14);formats.addView(unitsButton,unitsParams);
        updateFormatButtons();
        hourButton.setOnClickListener(v->chooseFormat(true));
        unitsButton.setOnClickListener(v->chooseFormat(false));
        gap(targetCard,12);
        syncButton=button("Synchronizovat čas",true);targetCard.addView(syncButton,new LinearLayout.LayoutParams(-1,dp(54)));
        syncButton.setOnClickListener(v->requestStart(null));gap(targetCard,8);
        manualButton=button("Připojit podle Bluetooth adresy",false);targetCard.addView(manualButton,new LinearLayout.LayoutParams(-1,dp(48)));manualButton.setOnClickListener(v->manualDialog());
        cancelButton=button("Zrušit",false);targetCard.addView(cancelButton,new LinearLayout.LayoutParams(-1,dp(48)));cancelButton.setVisibility(View.GONE);cancelButton.setOnClickListener(v->finish(false,"Zrušeno","Synchronizace byla ukončena uživatelem."));
        LinearLayout stateCard=card(root);statusTitle=label("Připraveno",19,TEXT,true);stateCard.addView(statusTitle);gap(stateCard,7);
        statusDetail=label("Zapni Bluetooth, měj hodinky poblíž a klepni na synchronizaci.",15,MUTED,false);stateCard.addView(statusDetail);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));stateCard.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));progress.setVisibility(View.GONE);
        gap(stateCard,12);lastSync=label("",13,MUTED,false);stateCard.addView(lastSync);refreshLastSync();
        gap(root,14);logButton=button("Zobrazit diagnostiku",false);root.addView(logButton,new LinearLayout.LayoutParams(-1,dp(48)));
        logPanel=card(root);logPanel.setVisibility(View.GONE);logText=label("Zatím žádné záznamy.",12,TEXT,false);logText.setTypeface(Typeface.MONOSPACE);logText.setTextIsSelectable(true);logPanel.addView(logText);gap(logPanel,12);
        copyLogButton=button("Kopírovat diagnostiku",false);logPanel.addView(copyLogButton,new LinearLayout.LayoutParams(-1,dp(48)));copyLogButton.setOnClickListener(v->{ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(ClipData.newPlainText("PowerWatch 2",log.toString()));Toast.makeText(this,tr("Zkopírováno"),Toast.LENGTH_SHORT).show();});
        logButton.setOnClickListener(v->{boolean open=logPanel.getVisibility()!=View.VISIBLE;logPanel.setVisibility(open?View.VISIBLE:View.GONE);logButton.setText(tr(open?"Skrýt diagnostiku":"Zobrazit diagnostiku"));});
        setContentView(scroll);
        showState(currentTitle,currentDetail,currentColor);updateClock();if(log.length()>0)logText.setText(log.toString());
    }
    private String formatName(boolean hour,int choice){
        if(choice==Protocol.KEEP_EXISTING)return tr("Zachovat");
        if(hour)return choice==1?"24 h":"12 h (AM/PM)";
        return tr(choice==1?"Metrické":"Imperiální");
    }
    private void updateFormatButtons(){
        hourButton.setText(tr("Formát času")+": "+formatName(true,hourChoice)+"  ▾");
        unitsButton.setText(tr("Jednotky")+": "+formatName(false,unitsChoice)+"  ▾");
    }
    private void chooseFormat(boolean hour){
        if(busy)return;
        final int[] choices={1,0,Protocol.KEEP_EXISTING};
        String[] names=new String[choices.length];int chosen=0;int current=hour?hourChoice:unitsChoice;
        for(int i=0;i<choices.length;i++){names[i]=formatName(hour,choices[i]);if(choices[i]==current)chosen=i;}
        new AlertDialog.Builder(this).setTitle(tr(hour?"Formát času":"Jednotky")).setSingleChoiceItems(names,chosen,(dialog,index)->{
            if(hour)hourChoice=choices[index];else unitsChoice=choices[index];
            getPreferences(MODE_PRIVATE).edit().putInt("hourChoice",hourChoice).putInt("unitsChoice",unitsChoice).apply();
            updateFormatButtons();dialog.dismiss();
        }).setNegativeButton(tr("Zrušit"),null).show();
    }
    private String tr(String s){return english?I18n.english(s):s;}
    private String format(long ms,String pattern) {return new SimpleDateFormat(pattern,english?Locale.ENGLISH:new Locale("cs","CZ")).format(new Date(ms));}
    private String watchTime(Protocol.Settings settings){
        SimpleDateFormat f=new SimpleDateFormat(english?"yyyy-MM-dd HH:mm:ss":"d. M. yyyy HH:mm:ss",english?Locale.ENGLISH:new Locale("cs","CZ"));
        f.setTimeZone(new SimpleTimeZone(settings.offsetMinutes*60000,offsetText(settings.offsetMinutes)));
        return f.format(new Date(settings.utcSeconds*1000));
    }
    private void refreshWatchInfo(){
        if(displayedWatch==null){watchInfo.setText(tr("Pásmo a formáty se načtou z hodinek."));return;}
        watchInfo.setText(tr("Poslední odečet: ")+watchTime(displayedWatch)+"  ·  "+offsetText(displayedWatch.offsetMinutes)+"\n"+tr("Formát: ")+(displayedWatch.hourFormat==1?"24 h":"12 h")+"  ·  "+tr(displayedWatch.units==1?"metrické jednotky":"imperiální jednotky"));
    }
    private String offsetText(int offset) {int n=Math.abs(offset);return String.format(Locale.ROOT,"UTC%s%02d:%02d",offset<0?"-":"+",n/60,n%60);}
    private void updateClock() {long now=System.currentTimeMillis();clock.setText(format(now,"HH:mm:ss"));date.setText(format(now,english?"EEEE, d MMMM yyyy":"EEEE d. MMMM yyyy"));zone.setText(offsetText(Protocol.offsetAt(now))+"  ·  "+TimeZone.getDefault().getID());}
    private void refreshLastSync(){long n=getPreferences(MODE_PRIVATE).getLong("lastVerified",0);lastSync.setText(tr(n==0?"Poslední ověřená synchronizace: dosud žádná":"Poslední ověřená synchronizace: " + format(n,english?"yyyy-MM-dd HH:mm:ss":"d. M. yyyy HH:mm:ss")));}
    private void info(String s){if(log.length()>18000)log.delete(0,log.length()-10000);log.append(format(System.currentTimeMillis(),"HH:mm:ss.SSS")).append("  ").append(tr(s)).append('\n');logText.setText(log.toString());}
    private void showState(String title,String detail,int color){currentTitle=title;currentDetail=detail;currentColor=color;statusTitle.setText(tr(title));statusTitle.setTextColor(color);statusDetail.setText(tr(detail));}
    private void setBusy(boolean b){busy=b;languageButton.setEnabled(!b);watchZoneButton.setEnabled(!b);phoneZoneButton.setEnabled(!b);hourButton.setEnabled(!b);unitsButton.setEnabled(!b);syncButton.setEnabled(!b);syncButton.setVisibility(b?View.GONE:View.VISIBLE);manualButton.setVisibility(b?View.GONE:View.VISIBLE);cancelButton.setVisibility(b?View.VISIBLE:View.GONE);progress.setVisibility(b?View.VISIBLE:View.GONE);}
    private String pendingAddress;
    private String[] neededPermissions(){return Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};}
    private boolean allowed(){for(String p:neededPermissions())if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)return false;return true;}
    private void requestStart(String manual){
        if(busy||destroyed)return; pendingAddress=manual;
        if(adapter==null){showState("Bluetooth není dostupný","Telefon nepodporuje Bluetooth LE.",ERROR);return;}
        if(!allowed()){requestPermissions(neededPermissions(),PERMISSIONS);return;}
        try{if(!adapter.isEnabled()){startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),ENABLE_BT);return;}startSession(manual);}catch(Exception e){showState("Bluetooth není dostupný",e.getMessage()==null?"Zkontroluj oprávnění Bluetooth.":e.getMessage(),ERROR);}
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grant){super.onRequestPermissionsResult(code,p,grant);if(code==PERMISSIONS){if(allowed())requestStart(pendingAddress);else showState("Chybí oprávnění","Povol v nastavení Androidu přístup k zařízením v okolí a zkus znovu.",WARNING);}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==ENABLE_BT){if(result==RESULT_OK)requestStart(pendingAddress);else showState("Bluetooth je vypnutý","Zapni Bluetooth a zkus to znovu.",WARNING);}}
    private void manualDialog(){EditText input=new EditText(this);input.setSingleLine(true);input.setHint("AA:BB:CC:DD:EE:FF");String prev=getPreferences(MODE_PRIVATE).getString("address","");if(!prev.isEmpty())input.setText(prev);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("Bluetooth adresa hodinek")).setMessage(tr("Adresu najdeš například v nRF Connect. Správná služba bude ještě ověřena.")).setView(input).setNegativeButton(tr("Zrušit"),null).setPositiveButton(tr("Připojit"),null).create();d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String a=input.getText().toString().trim().toUpperCase(Locale.ROOT);if(!BluetoothAdapter.checkBluetoothAddress(a)){input.setError(tr("Neplatná Bluetooth adresa"));return;}d.dismiss();requestStart(a);}));d.show();}
    private void startSession(String address){
        setBusy(true);timeConfirmed=false;phase=Phase.READ_BEFORE;setAttempted=false;verificationRetries=0;prior=null;verified=null;displayedWatch=null;refreshWatchInfo();sessionUseWatchZone=useWatchZone;sessionHourChoice=hourChoice;sessionUnitsChoice=unitsChoice;legacyRead=false;readCommandStarted=false;havePreviousAck=false;controlAckWriting=false;controlAckPending=false;log.setLength(0);info("PowerWatch 2 Offline 1.5; pouze lokální BLE");
        if(address!=null){try{connect(adapter.getRemoteDevice(address));}catch(Exception e){finish(false,"Připojení selhalo",e.toString());}return;}
        found.clear();state=State.SCAN;showState("Vyhledávám hodinky…","Vyhledávání Bluetooth LE. Hodinky měj v dosahu.",TEXT);
        try{
            scanner=adapter.getBluetoothLeScanner();if(scanner==null)throw new IllegalStateException("BLE skener není dostupný");
            activeScan=new ScanCallback(){
                @Override public void onScanResult(int type,ScanResult r){main.post(()->{if(state==State.SCAN && activeScan==this)acceptScan(r);});}
                @Override public void onBatchScanResults(List<ScanResult> rs){main.post(()->{if(state==State.SCAN && activeScan==this)for(ScanResult r:rs)acceptScan(r);});}
                @Override public void onScanFailed(int code){main.post(()->{if(state==State.SCAN && activeScan==this)finish(false,"Vyhledávání selhalo","Chyba BLE skeneru: "+code);});}
            };
            scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),activeScan);
            schedule(6500,()->selectFound());
        }catch(Exception e){finish(false,"Vyhledávání selhalo",e.toString());}
    }
    private void acceptScan(ScanResult r){try{
        ScanRecord rec=r.getScanRecord();String name=rec==null?null:rec.getDeviceName();if(name==null)name=r.getDevice().getName();
        boolean match=Protocol.matchesWatchName(name);
        if(rec!=null&&rec.getServiceUuids()!=null)for(ParcelUuid u:rec.getServiceUuids())if(SERVICE.equals(u.getUuid()))match=true;
        if(!match)return;
        String addr=r.getDevice().getAddress();if(!found.containsKey(addr)){found.put(addr,r.getDevice());info("Nalezeny hodinky: "+addr);showState("Nalezeno: "+found.size(),"Dokončuji vyhledávání…",TEXT);}
    }catch(SecurityException e){finish(false,"Chybí oprávnění","Povol Bluetooth v nastavení Androidu.");}}
    private void stopScan(){ScanCallback cb=activeScan;activeScan=null;if(scanner!=null&&cb!=null)try{scanner.stopScan(cb);}catch(Exception ignored){}scanner=null;}
    private void selectFound(){if(state!=State.SCAN)return;stopScan();clearTimer();if(found.isEmpty()){finish(false,"Hodinky nenalezeny","Ukonči spojení v nRF Connect, přibliž hodinky nebo zkus ruční Bluetooth adresu.");return;}
        if(found.size()==1){connect(found.values().iterator().next());return;}
        state=State.CHOOSE;List<BluetoothDevice> devices=new ArrayList<>(found.values());String[] names=new String[devices.size()];for(int i=0;i<names.length;i++)names[i]=deviceName(devices.get(i))+"  ·  "+devices.get(i).getAddress();
        choice=new AlertDialog.Builder(this).setTitle(tr("Vyber svoje PowerWatch 2")).setItems(names,(d,i)->{choice=null;connect(devices.get(i));}).setNegativeButton(tr("Zrušit"),(d,i)->finish(false,"Zrušeno","Nebyla vybrána žádná zařízení.")).setOnCancelListener(d->finish(false,"Zrušeno","Nebyla vybrána žádná zařízení.")).create();choice.show();
    }
    private String deviceName(BluetoothDevice d){try{String n=d.getName();return n==null||n.trim().isEmpty()?"POWERWATCH 2":n;}catch(SecurityException e){return "POWERWATCH 2";}}
    private void connect(BluetoothDevice d){clearTimer();state=State.CONNECT;readCommandStarted=false;selectedAddress=d.getAddress();selectedName=deviceName(d);deviceLabel.setText(selectedName+"\n"+selectedAddress);showState("Připojuji hodinky…","Navazuji místní Bluetooth spojení.",TEXT);info("Připojení: "+selectedAddress);
        try{gatt=d.connectGatt(this,false,gattCallback,BluetoothDevice.TRANSPORT_LE);if(gatt==null)throw new IllegalStateException("connectGatt vrátil null");schedule(20000,()->finish(false,"Připojení se nezdařilo","Hodinky včas neodpověděly. Ukonči ostatní BLE aplikace a zkus znovu."));}catch(Exception e){finish(false,"Připojení se nezdařilo",e.toString());}}
    private void onGatt(BluetoothGatt source,Runnable action){main.post(()->{if(destroyed||source!=gatt||!busy)return;try{action.run();}catch(Exception e){finish(false,"Chyba Bluetooth",e.getMessage()==null?e.toString():e.getMessage());}});}
    private final BluetoothGattCallback gattCallback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int status,int newState){onGatt(g,()->{
            info("GATT status "+status+", stav "+newState);
            if(status==BluetoothGatt.GATT_SUCCESS&&newState==BluetoothProfile.STATE_CONNECTED&&state==State.CONNECT){state=State.DISCOVER;showState("Načítám služby…","Ověřuji komunikační službu PowerWatch 2.",TEXT);if(!g.discoverServices())throw new IllegalStateException("Nelze vyhledat GATT služby");schedule(12000,()->finish(false,"Služby nenalezeny","Hodinky nevrátily seznam služeb."));}
            else if(newState==BluetoothProfile.STATE_DISCONNECTED||status!=BluetoothGatt.GATT_SUCCESS){
                if(state==State.QUIET&&phase==Phase.READ_BEFORE&&prior!=null&&newState==BluetoothProfile.STATE_DISCONNECTED){
                    info("Hodinky samy ukončily čtecí relaci.");nextPhase();
                }else finish(false,"Hodinky se odpojily","GATT status "+status+". Zkus znovu po ukončení ostatních spojení.");
            }
        });}
        @Override public void onServicesDiscovered(BluetoothGatt g,int status){onGatt(g,()->{
            if(state!=State.DISCOVER)return;if(status!=BluetoothGatt.GATT_SUCCESS)throw new IllegalStateException("Zjištění služeb: "+status);
            BluetoothGattService svc=g.getService(SERVICE);if(svc==null)throw new IllegalStateException("Nenalezena ověřená služba PowerWatch 2. Nic nebylo zapsáno.");
            writeChar=svc.getCharacteristic(WRITE);dataChar=svc.getCharacteristic(DATA);eventChar=svc.getCharacteristic(EVENT);
            if(writeChar==null||dataChar==null||eventChar==null)throw new IllegalStateException("Chybí očekávané charakteristiky. Nic nebylo zapsáno.");
            if((writeChar.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)==0||(eventChar.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)==0)throw new IllegalStateException("Neočekávané vlastnosti služby.");
            info("Služba 1011 a charakteristiky 0011/12/13 nalezeny");enable(dataChar,State.ENABLE_DATA);
        });}
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int status){onGatt(g,()->{
            if(status!=BluetoothGatt.GATT_SUCCESS)throw new IllegalStateException("Notifikace: "+status);
            UUID id=d.getCharacteristic().getUuid();if(state==State.ENABLE_DATA&&DATA.equals(id))enable(eventChar,State.ENABLE_EVENT);else if(state==State.ENABLE_EVENT&&EVENT.equals(id)){info("Notifikace 0012 a 0013 aktivní");final Phase first=phase;schedule(700,()->{if(!busy||state!=State.ENABLE_EVENT)return;try{startCommand(first);}catch(Exception e){finish(false,"Chyba Bluetooth",e.toString());}});}
        });}
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){onGatt(g,()->{
            UUID id=c.getUuid();if(state==State.COMMAND&&WRITE.equals(id)){if(status!=BluetoothGatt.GATT_SUCCESS)throw new IllegalStateException("Zápis: "+status);writeDone=true;maybeControlAck();maybeConfirm();}
            else if(state==State.ACK&&EVENT.equals(id)){if(status!=BluetoothGatt.GATT_SUCCESS)throw new IllegalStateException("Potvrzení: "+status);afterAck();}
            else if(state==State.COMMAND&&EVENT.equals(id)&&controlAckWriting){if(status!=BluetoothGatt.GATT_SUCCESS)throw new IllegalStateException("Opakované ACK: "+status);controlAckWriting=false;info("TX opakované ACK (0013)");maybeControlAck();maybeConfirm();}
        });}
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){byte[] copy=value.clone();UUID id=c.getUuid();onGatt(g,()->notification(id,copy));}
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){if(Build.VERSION.SDK_INT>=33)return;byte[] v=c.getValue();if(v==null)return;byte[] copy=v.clone();UUID id=c.getUuid();onGatt(g,()->notification(id,copy));}
    };
    @SuppressWarnings("deprecation") private void enable(BluetoothGattCharacteristic c,State next){
        state=next;if((c.getProperties()&BluetoothGattCharacteristic.PROPERTY_NOTIFY)==0||!gatt.setCharacteristicNotification(c,true))throw new IllegalStateException("Nelze povolit notifikace");
        BluetoothGattDescriptor d=c.getDescriptor(CCCD);if(d==null)throw new IllegalStateException("Chybí CCCD deskriptor");boolean ok;
        if(Build.VERSION.SDK_INT>=33)ok=gatt.writeDescriptor(d,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)==BluetoothStatusCodes.SUCCESS;
        else{d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);ok=gatt.writeDescriptor(d);}
        if(!ok)throw new IllegalStateException("Povolení notifikací selhalo");schedule(8000,()->finish(false,"Notifikace nebyly potvrzeny","Hodinky neodpověděly při aktivaci notifikací."));
    }
    @SuppressWarnings("deprecation") private boolean write(BluetoothGattCharacteristic c,byte[] bytes){if(Build.VERSION.SDK_INT>=33)return gatt.writeCharacteristic(c,bytes,BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)==BluetoothStatusCodes.SUCCESS;
        c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);c.setValue(bytes);return gatt.writeCharacteristic(c);}
    private void startCommand(Phase p){phase=p;state=State.COMMAND;receiver.reset();writeDone=false;watchAck=false;response=null;controlAckPending=false;controlAckWriting=false;ackResends=0;byte[] packet;
        if(p==Phase.SET){
            if(prior==null)throw new IllegalStateException("Chybí ověřené nastavení hodinek.");
            long now=System.currentTimeMillis();sentSeconds=now/1000;sentOffset=Protocol.chooseOffset(prior,sessionUseWatchZone,now);
            sentHourFormat=Protocol.resolveFlag(sessionHourChoice,prior.hourFormat);
            sentUnits=Protocol.resolveFlag(sessionUnitsChoice,prior.units);
            packet=Protocol.setTime(sentSeconds,sentOffset,sentHourFormat,sentUnits);
            showState("Nastavuji čas…","Odesílám krátký příkaz 9002 v samostatném spojení.",TEXT);setAttempted=true;
            info("Zvolené pásmo: "+offsetText(sentOffset)+", formáty "+sentHourFormat+" / "+sentUnits);info("TX 9002: "+Protocol.hex(packet));
        }
        else{
            readCommandStarted=true;packet=Protocol.readSettings(legacyRead);
            if(p==Phase.READ_BEFORE)showState("Načítám nastavení hodinek…","Zjišťuji aktuální pásmo a formáty před zápisem.",TEXT);
            else showState("Ověřuji nový čas…","Kontroluji datum, čas a pásmo v novém Bluetooth spojení.",TEXT);
            info("TX "+(legacyRead?"9122":"9124")+" (čtení)");
        }
        if(!write(writeChar,packet))throw new IllegalStateException("Bluetooth odmítl odeslání příkazu");schedule(8000,()->finish(false,"Odpověď nedorazila","Hodinky nepotvrdily příkaz "+(p==Phase.SET?"9002":legacyRead?"9122":"9124")+" v časovém limitu."));
    }
    private void notification(UUID id,byte[] value){
        if(!DATA.equals(id)&&!EVENT.equals(id))return;
        String channel=DATA.equals(id)?"0012":"0013";
        // Profile data are not written to diagnostic logs, except unexpected short control/status frames.
        if(Protocol.isControlRequest(value)){
            info("RX požadavek na opakování ACK ("+channel+"): "+Protocol.hex(value)+" CRC="+Protocol.validCrc(value));
            if(state==State.QUIET){if(ackResends>=3)throw new IllegalStateException("Hodinky opakovaně žádají ACK");ackResends++;state=State.ACK_DELAY;schedule(200,this::sendResponseAck);}
            else if(state==State.COMMAND&&havePreviousAck){controlAckPending=true;maybeControlAck();}
            // During ACK_DELAY/ACK the acknowledgement is already scheduled or in flight.
            return;
        }
        if(state!=State.COMMAND)return;
        if(Arrays.equals(value,Protocol.ACK)){watchAck=true;info("RX ACK ("+channel+")");}
        else if(EVENT.equals(id)){info("Neočekávaný DTP event: "+Protocol.hex(value));}
        else if(DATA.equals(id)){
            if(receiver.isEmpty())info("RX "+channel+" hlavička: "+Protocol.hex(Arrays.copyOf(value,Math.min(value.length,4)))+" ("+value.length+" B)");
            byte[] b;
            try{b=receiver.add(value);}catch(IllegalArgumentException ex){info("Vadný fragment ("+channel+"): "+Protocol.hex(value));throw ex;}
            if(b!=null){response=b;info("RX "+b.length+" B, CRC32 v pořádku"+(b.length<=4?": "+Protocol.hex(b):""));}
        }
        maybeConfirm();
    }
    private void maybeControlAck(){
        if(state!=State.COMMAND||!writeDone||!controlAckPending||controlAckWriting)return;
        if(ackResends>=3)throw new IllegalStateException("Hodinky opakovaně žádají ACK");
        ackResends++;controlAckPending=false;controlAckWriting=true;
        if(!write(eventChar,Protocol.ACK))throw new IllegalStateException("Nelze zopakovat ACK do 0013");
    }
    private void maybeConfirm(){if(state!=State.COMMAND||!writeDone||!watchAck||response==null||controlAckPending||controlAckWriting)return;
        if(phase==Phase.SET){if(!Protocol.isSuccess(response)){throw new IllegalStateException("Hodinky odmítly 9002: "+Protocol.hex(response));}timeConfirmed=true;info("E200 – hodinky potvrdily nastavení času");}
        else{
            Protocol.Settings read=Protocol.settings(response,legacyRead);
            if(phase==Phase.READ_BEFORE)prior=read;else verified=read;
            displayedWatch=read;refreshWatchInfo();info("Odečet hodinek: "+watchTime(read)+" · "+offsetText(read.offsetMinutes)+", formáty "+read.hourFormat+" / "+read.units);
        }
        state=State.ACK_DELAY;
        // The original app waits 200 ms before sending its response ACK.
        schedule(200,this::sendResponseAck);
    }
    private void sendResponseAck(){
        if(!busy||state!=State.ACK_DELAY)return;
        state=State.ACK;
        try{if(!write(eventChar,Protocol.ACK))throw new IllegalStateException("Nelze poslat ACK do 0013");schedule(5000,()->finish(false,"Potvrzení nedokončeno","Android nepotvrdil odeslání ACK."));}
        catch(Exception e){finish(false,"Chyba Bluetooth",e.toString());}
    }
    private void afterAck(){
        clearTimer();havePreviousAck=true;info("TX ACK (0013); čekám na zpracování hodinkami");state=State.QUIET;
        // A write-without-response callback only confirms acceptance by the local Android stack.
        // Leave time for the watch to finish its previous DTP transaction before the next write.
        long quiet=phase==Phase.READ_BEFORE?12000L:800L;
        if(phase==Phase.READ_BEFORE){info("Čekám na ukončení čtecí relace hodinkami (max. 12 s).");
            showState("Čekám na hodinky…","Nechávám dokončit čtecí relaci před zápisem.",TEXT);}
        schedule(quiet,()->{if(!busy||state!=State.QUIET)return;try{nextPhase();}catch(Exception e){finish(false,"Chyba Bluetooth",e.toString());}});
    }
    private void nextPhase(){
        if(phase==Phase.READ_BEFORE){reconnectTo(Phase.SET,"Nastavení hodinek načteno.");return;}
        if(phase==Phase.SET){reconnectTo(Phase.READ_AFTER,"Zápis potvrzen.");return;}
        long diff=Math.abs(verified.utcSeconds-System.currentTimeMillis()/1000);
        boolean pass=diff<=10&&Protocol.matchesSettings(verified,sentOffset,sentHourFormat,sentUnits);
        info("Zpětné čtení: "+watchTime(verified)+", odchylka "+diff+" s, pásmo hodinek "+offsetText(verified.offsetMinutes)+", formáty "+verified.hourFormat+" / "+verified.units);
        if(pass){
            boolean writeConfirmed=timeConfirmed;
            getPreferences(MODE_PRIVATE).edit().putLong("lastVerified",System.currentTimeMillis()).putString("address",selectedAddress).apply();refreshLastSync();
            finish(true,writeConfirmed?"Čas úspěšně nastaven":"Správný čas ověřen","Datum, čas, pásmo a formáty ověřeny zpětným čtením. Odchylka od telefonu: "+diff+" s."+(writeConfirmed?"":" Zápis samotný ale hodinky nepotvrdily (E200)."));
        }
        else finish(false,timeConfirmed?"Zápis potvrzen, odchylka při kontrole":"Čas se nepodařilo ověřit","Hodinky hlásí odchylku "+diff+" s nebo jiné nastavení pásma/jednotek. Zkontroluj displej hodinek.");
    }
    private void reconnectTo(Phase next,String reason){
        if(!busy)return;
        info(reason+" Odpojuji; další příkaz bude v nové relaci.");cleanup();phase=next;havePreviousAck=false;controlAckPending=false;controlAckWriting=false;readCommandStarted=false;
        info("Prodleva před novým spojením: 15 s");
        showState(next==Phase.SET?"Připravuji zápis…":next==Phase.READ_BEFORE?"Zkouším starší čtecí příkaz…":"Ověřuji čas…","Čekám 15 sekund na uvolnění předchozí Bluetooth relace.",TEXT);
        schedule(SESSION_COOLDOWN_MS,()->{if(!busy||phase!=next)return;try{info("Nové spojení: "+(next==Phase.SET?"9002":legacyRead?"9122":"9124"));connect(adapter.getRemoteDevice(selectedAddress));}catch(Exception e){finish(false,"Připojení se nezdařilo",e.toString());}});
    }
    private void schedule(long ms,Runnable r){clearTimer();timer=r;main.postDelayed(timer,ms);}
    private void clearTimer(){if(timer!=null){main.removeCallbacks(timer);timer=null;}}
    private void cleanup(){clearTimer();stopScan();if(choice!=null){choice.setOnCancelListener(null);choice.dismiss();choice=null;}BluetoothGatt old=gatt;gatt=null;writeChar=null;dataChar=null;eventChar=null;state=State.IDLE;if(old!=null){try{old.disconnect();}catch(Exception ignored){}try{old.close();}catch(Exception ignored){}}}
    private void finish(boolean ok,String title,String detail){if(!busy)return;if(!ok&&!title.equals("Zrušeno")){
        if(phase==Phase.READ_BEFORE&&readCommandStarted&&!legacyRead&&prior==null){info(title+": "+detail);legacyRead=true;reconnectTo(Phase.READ_BEFORE,"Zkouším kompatibilní čtení 9122.");return;}
        if(phase==Phase.SET&&setAttempted){info(title+": "+detail);reconnectTo(Phase.READ_AFTER,"Zápis nebyl jednoznačně potvrzen; pokusím se jej pouze přečíst.");return;}
        if(phase==Phase.READ_AFTER&&verified==null&&verificationRetries<1&&
            (title.equals("Hodinky se odpojily")||title.equals("Připojení se nezdařilo")||title.equals("Odpověď nedorazila")||title.equals("Služby nenalezeny")||title.equals("Notifikace nebyly potvrzeny"))){
            verificationRetries++;info(title+": "+detail);reconnectTo(Phase.READ_AFTER,"Opakuji pouze kontrolní čtení; žádný další zápis.");return;
        }
        }boolean confirmed=timeConfirmed;cleanup();setBusy(false);if(!ok&&confirmed){if(!title.startsWith("Zápis potvrzen")){detail="Hodinky potvrdily nastavení (E200), ale následná kontrola nebyla dokončena. "+detail;title="Čas odeslán – kontrola nedokončena";}showState(title,detail,WARNING);}else showState(title,detail,ok?ACCENT:ERROR);info(title+": "+detail);}
    @Override protected void onDestroy(){destroyed=true;main.removeCallbacks(tick);cleanup();super.onDestroy();}
}
