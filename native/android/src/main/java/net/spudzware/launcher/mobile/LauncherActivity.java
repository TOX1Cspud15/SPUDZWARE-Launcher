package net.spudzware.launcher.mobile;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.ServiceConnection;
import net.spudzware.launcher.mobile.hosting.*;
import org.json.*;
import java.util.concurrent.*;

/** Phone-native layout. Windows/shared Microsoft authentication implementations are unchanged. */
public final class LauncherActivity extends Activity {
    private final PhoneStartupPolicy opening=new PhoneStartupPolicy();private PhoneStartupScreen openingScreen;private boolean restoreStarted,foreground;
    private InstanceEditor instanceEditor;private RuntimeScreen runtimeScreen;private String runtimeProblem="";private NativeStartup startup;private TextView serviceStatus;private boolean startupDismissed;private final java.util.ArrayList<TextView> startupRows=new java.util.ArrayList<>();
    private LinearLayout root,content;private MicrosoftAuth auth;private NativeSettings settings;private NativeInstances instances;private DeviceCodeView panel;private HostScreen host;
    private volatile HostHttp directoryHttp;private ContentScreen contentScreen;private NativeCatalog catalog;private ServiceAccount serviceAccount;private JSONObject serviceLink;private String serviceNotice="",page="Home";private JSONObject hardware;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Handler ui=new Handler(Looper.getMainLooper());private boolean linking,closed;
    private final java.util.ArrayDeque<String> history=new java.util.ArrayDeque<>();
    private String imageTarget="";private boolean serviceSigningIn;private int serviceLoginEpoch;private Future<?> serviceLogin;private char[] servicePassword;
    private final Runnable pollLink=()->{if(!linking||closed)return;worker.execute(()->{try{JSONObject response=serviceAccount.pollLink();String status=response.getString("status");runOnUiThread(()->{if(closed)return;if(status.equals("pending"))ui.postDelayed(pollLinkTask(),5000);else{linking=false;serviceLink=null;serviceNotice=status.equals("approved")?"SPUDZWARE account connected.":"SPUDZWARE link "+status+".";if(page.equals("Account"))render();}});}catch(Exception e){runOnUiThread(()->{if(closed)return;linking=false;serviceLink=null;serviceAccount.cancelLink();serviceNotice=HostProtocol.safeLog(e.getMessage());if(page.equals("Account"))render();});}});};
    private Runnable pollLinkTask(){return pollLink;}
    private net.spudzware.nativecore.update.LauncherUpdateClient updater;
    private String exportInstance = "", exportWorld = "";

    void exportWorld(String id, String name) {
        exportInstance = id;
        exportWorld = name;
        try {
            startActivityForResult(PhoneWorldExport.destination(name), PhoneWorldExport.REQUEST);
        } catch (ActivityNotFoundException error) {
            exportInstance = exportWorld = "";
            message("A file picker is required to export a world.");
        }
    }

    @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().setStatusBarColor(PhoneUi.BACK);getWindow().setNavigationBarColor(PhoneUi.BACK);getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        settings=new NativeSettings(this,BuildConfig.DEBUG);instances=new NativeInstances(this);catalog=new NativeCatalog(this,instances);contentScreen=new ContentScreen(this,instances,this::selected,this::message,this::navigate,()->auth!=null&&auth.snapshot().ready(),()->{if(java.util.Arrays.asList("Home","Instances","Downloads").contains(page))render();});serviceAccount=new ServiceAccount(this);host=new HostScreen(this,serviceAccount,()->navigate("Account"),this::message);
        auth=MicrosoftAuth.forPhone(new SecureVault(this),s->runOnUiThread(()->accountChanged(s)));
        instanceEditor=new InstanceEditor(this,instances,catalog,settings,this::selected,()->{page="Home";render();});
        try{runtimeScreen=new RuntimeScreen(this,instances,catalog,()->auth.snapshot(),this::selected,this::render);}catch(Exception e){runtimeProblem="Runtime configuration unavailable: "+e.getMessage();}
        root=new LinearLayout(this);root.setOrientation(1);root.setFocusableInTouchMode(true);root.setBackgroundColor(PhoneUi.BACK);setContentView(root);
        root.setOnApplyWindowInsetsListener((view,insets)->{int top,bottom,left,right;if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());top=bars.top;bottom=Math.max(bars.bottom,ime.bottom);left=bars.left;right=bars.right;}else{top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();left=insets.getSystemWindowInsetLeft();right=insets.getSystemWindowInsetRight();}view.setPadding(left,top,right,bottom);return insets;});root.requestApplyInsets();
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        startup=new NativeStartup(this,instances,settings,()->{try{return serviceAccount.token();}catch(Exception e){return null;}},()->runOnUiThread(this::startupChanged));
        if(state!=null){exportInstance=state.getString("exportInstance","");exportWorld=state.getString("exportWorld","");contentScreen.restore(state);page=state.getString("page","Home");imageTarget=state.getString("imageTarget","");}if(getIntent().getBooleanExtra("openHost",false))page="Host";render();restoreStarted=true;auth.restore();updater=new net.spudzware.nativecore.update.LauncherUpdateClient(this,settings,()->runtimeScreen!=null&&runtimeScreen.isBusy());updater.checkOnLaunch();worker.execute(()->{try{hardware=DeviceProfile.detect(this);runOnUiThread(()->{if(page.equals("Home"))render();});}catch(Exception e){message("Device diagnostics unavailable.");}});
    }
    private void accountChanged(MicrosoftAuth.Snapshot s){
        if(closed)return;
        if(restoreStarted&&opening.accountState(s.status)){render();return;}
        if(opening.waiting()){if(openingScreen!=null)openingScreen.stage(s.status);return;}
        if(panel!=null)panel.show(s);
        if((page.equals("Account")&&(!s.status.equals("waiting")||panel==null))||page.equals("Home"))render();
    }
    private void openStartupAccount(){opening.openAccount();page="Account";render();}
    private void navigate(String name){if(!name.equals(page)){history.addLast(page);if(history.size()>12)history.removeFirst();}if(!name.equals("Account"))cancelServiceLogin();host.hide();if(name.equals("Downloads"))contentScreen.background();else{contentScreen.hide();catalog.cancel();}HostHttp directory=directoryHttp;if(directory!=null)directory.cancel();page=name;render();}
    private void message(String value){runOnUiThread(()->{if(!closed&&!isFinishing())new AlertDialog.Builder(this).setTitle("SPUDZWARE").setMessage(value==null?"Operation could not be completed.":value).setPositiveButton("OK",null).show();});}
    private void render(){
        if(closed||isFinishing())return;
        if(restoreStarted)opening.accountState(auth.snapshot().status);
        if(opening.waiting()){
            if(openingScreen==null)openingScreen=new PhoneStartupScreen(this,this::openStartupAccount);
            if(openingScreen.getParent()==null){root.removeAllViews();root.addView(openingScreen,new LinearLayout.LayoutParams(-1,-1));}
            openingScreen.stage(auth.snapshot().status);openingScreen.foreground(foreground);return;
        }
        if(openingScreen!=null){openingScreen.close();openingScreen=null;}
        if(runtimeScreen!=null)runtimeScreen.refresh(false);
        panel=null;serviceStatus=null;startupRows.clear();root.removeAllViews();
        root.setBackground(PhoneHomeStyle.wallpaper(this,page.equals("Home")));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        content=new LinearLayout(this);content.setOrientation(1);
        content.setPadding(PhoneUi.dp(this,16),PhoneUi.dp(this,12),PhoneUi.dp(this,16),PhoneUi.dp(this,12));
        scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        brandHeader();
        if(page.equals("Downloads"))downloadsPage();else if(page.equals("Account"))accounts();else if(page.equals("Instances"))instancePage();else if(page.equals("Host")){Platform.detect(getPackageName()).requireLocalHosting();LinearLayout body=new LinearLayout(this);body.setOrientation(1);content.addView(body);host.show(body);}else if(page.equals("Mods")||page.equals("Modpacks"))mods();else if(page.equals("Servers"))servers();else home();
        PhoneHomeStyle.navigation(root,page,this::navigate);root.requestFocus();
    }
    private void brandHeader(){
        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);brand.setTag("phone-brand-header");
        ImageView logo=PhoneBranding.logo(this);brand.addView(logo,new LinearLayout.LayoutParams(PhoneUi.dp(this,54),PhoneUi.dp(this,54)));
        TextView title=new TextView(this);title.setText("SPUDZWARE");title.setTextSize(25);title.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));title.setTextColor(PhoneHomeStyle.WHITE);
        title.setMaxLines(1);title.setAutoSizeTextTypeUniformWithConfiguration(16,25,1,android.util.TypedValue.COMPLEX_UNIT_SP);title.setPadding(PhoneUi.dp(this,8),0,PhoneUi.dp(this,8),0);
        brand.addView(title,new LinearLayout.LayoutParams(0,PhoneUi.dp(this,54),1));
        brand.addView(PhoneHomeStyle.gear(this,this::appSettings),new LinearLayout.LayoutParams(PhoneUi.dp(this,48),PhoneUi.dp(this,48)));content.addView(brand);
        TextView tagline=PhoneHomeStyle.label(content,"PLAY · CONNECT · CREATE",10,PhoneHomeStyle.LILAC,true);tagline.setLetterSpacing(.16f);tagline.setPadding(PhoneUi.dp(this,3),PhoneUi.dp(this,8),0,0);
        serviceStatus=PhoneHomeStyle.label(content,"",11,PhoneHomeStyle.MUTED,false);serviceStatus.setMinHeight(PhoneUi.dp(this,40));serviceStatus.setGravity(Gravity.CENTER_VERTICAL);serviceStatus.setFocusable(true);
        PhoneHomeStyle.service(serviceStatus,startup==null?"Connecting…":startup.connection.label(),startup!=null&&startup.connection.state()==ServiceConnection.State.CONNECTED);
        serviceStatus.setOnClickListener(v->startupDetails());
    }
    private JSONObject selected(){try{return instances.selected(getPreferences(0).getString("instance",""));}catch(Exception e){return null;}}
    private void home(){
        JSONObject instance=selected();PhoneHomeStyle.section(content,"MY MINECRAFT INSTANCE");
        LinearLayout selector=PhoneHomeStyle.card(content);selector.setBackground(PhoneHomeStyle.hero(this));selector.setMinimumHeight(PhoneUi.dp(this,120));
        selector.setContentDescription("Choose Minecraft instance");selector.setFocusable(true);selector.setClickable(true);selector.setOnClickListener(v->instanceSelector());
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);selector.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(instance!=null){
            LinearLayout imageBox=new LinearLayout(this);imageBox.setGravity(Gravity.CENTER);imageBox.setPadding(PhoneUi.dp(this,6),PhoneUi.dp(this,6),PhoneUi.dp(this,6),PhoneUi.dp(this,6));imageBox.setBackground(PhoneHomeStyle.glass(this,true));
            row.addView(imageBox,new LinearLayout.LayoutParams(PhoneUi.dp(this,72),PhoneUi.dp(this,80)));addInstanceImage(imageBox,instance,60);
        }
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(1);copy.setPadding(instance==null?0:PhoneUi.dp(this,12),PhoneUi.dp(this,3),0,PhoneUi.dp(this,3));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout nameRow=new LinearLayout(this);nameRow.setGravity(Gravity.CENTER_VERTICAL);copy.addView(nameRow,new LinearLayout.LayoutParams(-1,-2));
        TextView name=PhoneHomeStyle.label(nameRow,instance==null?"Create your first instance":instance.optString("name"),21,PhoneHomeStyle.WHITE,true);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        nameRow.addView(new PhoneHomeStyle.Icon(this,"caret",PhoneHomeStyle.LILAC),new LinearLayout.LayoutParams(PhoneUi.dp(this,18),PhoneUi.dp(this,18)));
        PhoneHomeStyle.space(copy,5);
        PhoneHomeStyle.label(copy,instance==null?"Choose a version and loader":"Minecraft "+instance.optString("minecraftVersion")+" · "+instance.optString("loader").toUpperCase(java.util.Locale.ROOT)+" "+instance.optString("loaderVersion"),12,PhoneHomeStyle.MUTED,false);
        PhoneHomeStyle.space(copy,9);String label=instance==null?"NOT INSTALLED":runtimeLabel(instance);PhoneHomeStyle.pill(copy,label,label.equals("INSTALLED")||label.equals("READY"));
        String recentWorld=runtimeScreen==null?"":runtimeScreen.recentWorld(instance);
        if(!recentWorld.isEmpty() && auth.snapshot().ready()){
            LinearLayout resume=PhoneHomeStyle.card(content);
            PhoneHomeStyle.label(resume,recentWorld,19,PhoneHomeStyle.WHITE,true);
            PhoneHomeStyle.button(resume,"Resume world","play",true,()->runtimeScreen.resumeWorld(recentWorld));
        }
        if(instance==null)PhoneHomeStyle.button(content,"+ CREATE NEW INSTANCE",null,true,this::createInstance);
        else{
            LinearLayout summary=PhoneHomeStyle.card(content);PhoneHomeStyle.heading(summary,"INSTANCE CONFIGURATION","sliders");PhoneHomeStyle.space(summary,14);
            LinearLayout facts=new LinearLayout(this);facts.setGravity(Gravity.CENTER_VERTICAL);summary.addView(facts,new LinearLayout.LayoutParams(-1,-2));
            for(int n=0;n<2;n++){
                if(n==1){View divider=new View(this);divider.setBackgroundColor(0xff493557);facts.addView(divider,new LinearLayout.LayoutParams(PhoneUi.dp(this,1),PhoneUi.dp(this,38)));}
                LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);cell.setPadding(n==0?0:PhoneUi.dp(this,13),0,PhoneUi.dp(this,4),0);facts.addView(cell,new LinearLayout.LayoutParams(0,-2,1));
                LinearLayout caption=new LinearLayout(this);caption.setGravity(Gravity.CENTER_VERTICAL);cell.addView(caption,new LinearLayout.LayoutParams(-1,-2));
                caption.addView(new PhoneHomeStyle.Icon(this,n==0?"cube":"layers",PhoneHomeStyle.LILAC),new LinearLayout.LayoutParams(PhoneUi.dp(this,17),PhoneUi.dp(this,17)));
                TextView captionText=PhoneHomeStyle.label(caption,n==0?"Minecraft":"Loader",12,PhoneHomeStyle.MUTED,false);captionText.setPadding(PhoneUi.dp(this,7),0,0,0);PhoneHomeStyle.space(cell,6);
                PhoneHomeStyle.label(cell,n==0?instance.optString("minecraftVersion"):instance.optString("loader").toUpperCase(java.util.Locale.ROOT)+" "+instance.optString("loaderVersion"),17,PhoneHomeStyle.WHITE,true);
            }
            PhoneHomeStyle.space(summary,14);LinearLayout controls=new LinearLayout(this);summary.addView(controls,new LinearLayout.LayoutParams(-1,-2));
            String[] labels={"Version","Loader","Settings"},icons={"cube","layers","settings"};Runnable[] actions={this::changeVersion,this::changeLoader,()->{if(runtimeScreen!=null)runtimeScreen.show();}};
            boolean compact=getResources().getConfiguration().screenWidthDp<350||getResources().getConfiguration().fontScale>1.15f;
            for(int n=0;n<3;n++){
                LinearLayout column=new LinearLayout(this);column.setOrientation(1);LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMargins(n==0?0:PhoneUi.dp(this,3),0,n==2?0:PhoneUi.dp(this,3),0);controls.addView(column,params);
                Button control=PhoneHomeStyle.button(column,labels[n],icons[n],false,actions[n]);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);control.setLayoutParams(cp);
                if(compact){android.graphics.drawable.Drawable glyph=control.getCompoundDrawablesRelative()[0];control.setCompoundDrawablesRelativeWithIntrinsicBounds(null,glyph,null,null);control.setMinimumHeight(PhoneUi.dp(this,62));control.setCompoundDrawablePadding(PhoneUi.dp(this,4));}
            }
            LinearLayout play=PhoneHomeStyle.card(content);LinearLayout playHeading=PhoneHomeStyle.heading(play,runtimeLabel(instance),"play");TextView playTitle=(TextView)playHeading.getChildAt(1);playTitle.setTextColor(PhoneHomeStyle.WHITE);playTitle.setTextSize(18);PhoneHomeStyle.space(play,8);
            boolean pendingPack=PackPresentation.pending(instance)||NativeOperations.activeInstance(instance.optString("id"));String action=pendingPack?"OPEN INSTALLATION":runtimeScreen==null?"SUPPORT PENDING":runtimeScreen.action(instance);
            Button primary=PhoneHomeStyle.button(play,action,action.equals("PLAY")?"play":null,true,()->{if(pendingPack)navigate("Downloads");else if(runtimeScreen!=null)runtimeScreen.primarySelected();});
            primary.setTextSize(action.equals("PLAY")?22:16);primary.setMinimumHeight(PhoneUi.dp(this,56));primary.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            primary.setEnabled(pendingPack||runtimeScreen!=null&&runtimeScreen.runtime.state(instance)!=InstanceInstallState.UNSUPPORTED);
            primary.setAlpha(primary.isEnabled()?1f:.5f);
            if(!action.equals("PLAY")){
                PhoneHomeStyle.space(play,8);PhoneHomeStyle.label(play,pendingPack?"Open the installation for its current task and recovery controls.":runtimeScreen!=null&&runtimeScreen.runtime.resumable(instance)?"Installation was interrupted. Review completed and remaining components before resuming.":"Review the components and download estimate before installing.",12,PhoneHomeStyle.MUTED,false);
            }
            if(!auth.snapshot().ready())PhoneHomeStyle.button(play,"Connect Minecraft account",null,false,()->navigate("Account"));
        }
        if(instance!=null)contentScreen.instanceJobs(content,instance);
        PhoneHomeStyle.space(content,6);PhoneUi.badge(content,"QUICK ACCESS");PhoneUi.actionRow(content,"Mods",()->navigate("Mods"),"Modpacks",()->navigate("Modpacks"));PhoneUi.actionRow(content,"Servers",()->navigate("Servers"),"Instances",this::instanceSelector);
    }
    private String runtimeLabel(JSONObject p){if(PackPresentation.pending(p)||NativeOperations.activeInstance(p.optString("id")))return PackPresentation.label(p);if(runtimeScreen==null)return "SUPPORT PENDING";if(runtimeScreen.hasInstalledSelection(p))return "INSTALLED";InstanceInstallState state=runtimeScreen.runtime.state(p);return state==InstanceInstallState.INSTALLED?"READY":state==InstanceInstallState.NOT_INSTALLED&&runtimeScreen.runtime.resumable(p)?SpudzwareMinecraftRuntime.progressLabel(runtimeScreen.runtime.progressSnapshot(p)):state.name().replace('_',' ');}
    private void instanceSelector(){
        LinearLayout body=PhoneUi.form(this);JSONObject current=selected();AlertDialog dialog=new AlertDialog.Builder(this).setTitle("My Minecraft instances").setView(PhoneUi.scrolled(this,body)).setNegativeButton("Back",null).create();
        try{JSONArray all=instances.read();for(int i=0;i<all.length();i++){JSONObject item=all.getJSONObject(i);boolean active=current!=null&&current.optString("id").equals(item.optString("id"));Button button=PhoneUi.button(body,(active?"✓  ":"")+item.optString("name")+"\nMinecraft "+item.optString("minecraftVersion")+" · "+item.optString("loader").toUpperCase(java.util.Locale.ROOT)+" "+item.optString("loaderVersion")+"\n"+runtimeLabel(item),active,()->{try{if(runtimeScreen!=null)runtimeScreen.cancel();contentScreen.hide();instances.select(item.getString("id"));getPreferences(0).edit().putString("instance",item.getString("id")).apply();dialog.dismiss();navigate("Home");}catch(Exception e){message(e.getMessage());}});button.setLayoutParams(new LinearLayout.LayoutParams(-1,PhoneUi.dp(this,104)));}
        }catch(Exception e){PhoneUi.text(body,"Instance metadata unavailable. Saved data is preserved.",16,PhoneUi.MUTED);}
        PhoneUi.button(body,"+ CREATE NEW INSTANCE",true,()->{dialog.dismiss();createInstance();});PhoneUi.button(body,"MANAGE INSTANCES",false,()->{dialog.dismiss();navigate("Instances");});dialog.show();
    }
    private void accounts(){PhoneUi.heading(content,"Accounts");MicrosoftAuth.Snapshot s=auth.snapshot();
        if(s.userCode!=null){LinearLayout microsoft=PhoneUi.card(content);panel=new DeviceCodeView(this,auth);microsoft.addView(panel);panel.show(s);styleCodePanel(panel);}
        PhoneUi.account(content,s,()->{try{auth.start(settings.microsoft());}catch(Exception e){message(e.getMessage());}},auth::signOut,auth::checkOwnershipAgain);
        if(s.status.equals("authorizing")||s.status.equals("requesting")||s.status.equals("restoring"))PhoneUi.button(content,"Cancel Microsoft sign-in",false,auth::cancel);
        LinearLayout spud=PhoneUi.card(content);PhoneUi.badge(spud,"SPUDZWARE · SERVICES & LOCAL HOSTING");try{JSONObject identity=serviceAccount.account();PhoneUi.heading(spud,identity==null?"Connect SPUDZWARE":identity.getString("name"));PhoneUi.text(spud,"Sign into your SPUDZWARE account for server services. Microsoft sign-in is separate, using Microsoft's Device Code above.",14,PhoneUi.MUTED);
            if(identity!=null){PhoneUi.text(spud,(startup!=null&&startup.connection.state()==ServiceConnection.State.CONNECTED?"Connected ✓ · ":"Saved session · ")+identity.getString("email"),14,PhoneUi.MUTED);PhoneUi.button(spud,"Sign out of SPUDZWARE",false,()->new AlertDialog.Builder(this).setTitle("Sign out of SPUDZWARE?").setMessage("Stop hosted servers first. Signing out disconnects the outbound tunnel; local worlds stay on this device.").setNegativeButton("Cancel",null).setPositiveButton("Sign out",(d,w)->{try{HostRepository repository=new HostRepository(this,serviceAccount);JSONArray servers=repository.list();for(int i=0;i<servers.length();i++)try(ServerWorkspace.Lease lease=ServerWorkspace.lock(repository.directory(servers.getJSONObject(i).getString("id")))){}serviceAccount.signOut();if(startup!=null)startup.connection.retry();render();}catch(Exception e){message("Stop or recover the hosted server before signing out.");}}).show());}
            else if(serviceSigningIn){PhoneUi.text(spud,"Signing into SPUDZWARE…",16,PhoneUi.MUTED);PhoneUi.button(spud,"Cancel SPUDZWARE sign-in",false,()->{cancelServiceLogin();serviceNotice="SPUDZWARE sign-in cancelled.";render();});}
            else {EditText email=PhoneUi.input(spud,"SPUDZWARE email","",false),password=PhoneUi.input(spud,"SPUDZWARE password","",false);email.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);password.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);email.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(254)});password.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1024)});email.setSaveEnabled(false);password.setSaveEnabled(false);
                PhoneUi.button(spud,"Sign in to SPUDZWARE",true,()->{if(serviceSigningIn)return;String address=email.getText().toString();char[] secret=new char[password.length()];android.text.TextUtils.getChars(password.getText(),0,password.length(),secret,0);password.getText().clear();try{ServiceLoginPolicy.email(address);ServiceLoginPolicy.password(secret);}catch(Exception e){java.util.Arrays.fill(secret,'\0');serviceNotice=e.getMessage();render();return;}servicePassword=secret;serviceSigningIn=true;serviceNotice="";int request=++serviceLoginEpoch;serviceLogin=worker.submit(()->{String result;try{serviceAccount.login(address,secret);result="SPUDZWARE account connected.";}catch(Exception e){result=e.getMessage();}finally{java.util.Arrays.fill(secret,'\0');}String notice=result;runOnUiThread(()->{if(closed||request!=serviceLoginEpoch)return;serviceSigningIn=false;servicePassword=null;serviceNotice=notice;if(startup!=null)startup.connection.retry();if(page.equals("Account"))render();});});render();});}
        }catch(Exception e){PhoneUi.text(spud,"Secure SPUDZWARE session unavailable; reconnect this account.",15,PhoneUi.MUTED);}if(!serviceNotice.isEmpty())PhoneUi.text(spud,serviceNotice,14,PhoneUi.MUTED);
        PhoneUi.button(content,"App settings",false,this::appSettings);
    }
    private void cancelServiceLogin(){serviceLoginEpoch++;serviceSigningIn=false;if(serviceLogin!=null)serviceLogin.cancel(true);if(servicePassword!=null){java.util.Arrays.fill(servicePassword,'\0');servicePassword=null;}if(serviceAccount!=null)serviceAccount.cancelLogin();}
    private void styleCodePanel(LinearLayout view){view.setPadding(0,PhoneUi.dp(this,12),0,0);for(int i=0;i<view.getChildCount();i++){View child=view.getChildAt(i);if(child instanceof Button){Button b=(Button)child;b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setBackground(PhoneUi.surface(Color.rgb(42,31,60),14,this));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,PhoneUi.dp(this,54));p.setMargins(0,PhoneUi.dp(this,5),0,PhoneUi.dp(this,5));b.setLayoutParams(p);}}}
    private void developerSetup(){LinearLayout form=PhoneUi.form(this);PhoneUi.text(form,"Development public configuration only. Official releases use the publisher Client ID. No client secret is requested.",14,PhoneUi.MUTED);EditText id=PhoneUi.input(form,"Public Application Client ID",settings.overrideId(),false);Spinner audience=new Spinner(this);audience.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"consumers","common"}));form.addView(audience);PhoneUi.button(form,"Save enabled development override",true,()->{try{settings.saveOverride(true,id.getText().toString(),audience.getSelectedItem().toString());message("Development public configuration saved.");}catch(Exception e){message("Enter a valid public Microsoft Client ID and matching audience.");}});PhoneUi.button(form,"Clear development override",false,()->{settings.clearOverride();id.setText("");message("Development override cleared.");});new AlertDialog.Builder(this).setTitle("Developer Microsoft setup").setView(PhoneUi.scrolled(this,form)).setPositiveButton("Close",null).show();}
    private void instancePage(){PhoneUi.heading(content,"Instances");try{JSONArray list=instances.read();for(int i=0;i<list.length();i++){JSONObject e=list.getJSONObject(i);LinearLayout card=PhoneUi.card(content);addInstanceImage(card,e,88);PhoneUi.heading(card,e.getString("name"));PhoneUi.button(card,"Customize instance",false,()->profileImage(e));PhoneUi.text(card,"Minecraft "+e.getString("minecraftVersion")+" · "+e.optString("loader")+" · "+QuestReadiness.modCount(e)+" Mods\n"+(PackPresentation.pending(e)?PackPresentation.label(e):runtimeScreen==null?e.getJSONObject("platformCompatibility").optString("android"):runtimeScreen.runtime.status(e)),15,PhoneUi.MUTED);PhoneUi.button(card,PackPresentation.pending(e)||NativeOperations.activeInstance(e.optString("id"))?"OPEN INSTALLATION":runtimeScreen==null?"SUPPORT PENDING":runtimeScreen.action(e),true,()->{try{instances.select(e.getString("id"));getPreferences(0).edit().putString("instance",e.getString("id")).apply();if(PackPresentation.pending(e)||NativeOperations.activeInstance(e.optString("id")))navigate("Downloads");else if(!auth.snapshot().ready())navigate("Account");else if(runtimeScreen!=null)runtimeScreen.primarySelected();}catch(Exception ex){message(ex.getMessage());}}).setEnabled(PackPresentation.pending(e)||NativeOperations.activeInstance(e.optString("id"))||runtimeScreen!=null&&runtimeScreen.runtime.state(e)!=InstanceInstallState.UNSUPPORTED&&runtimeScreen.runtime.state(e)!=InstanceInstallState.INSTALLING);PhoneUi.button(card,selected()!=null&&e.optString("id").equals(selected().optString("id"))?"Selected ✓":"Select instance",false,()->{try{instances.select(e.getString("id"));getPreferences(0).edit().putString("instance",e.getString("id")).apply();navigate("Home");}catch(Exception ex){message(ex.getMessage());}});}}catch(Exception e){PhoneUi.text(content,"Metadata could not load; existing data preserved.",16,PhoneUi.MUTED);}PhoneUi.text(content,"Latest official release: "+(startup==null||startup.latestRelease.isEmpty()?"Checking metadata…":startup.latestRelease),14,PhoneUi.VIOLET);PhoneUi.button(content,"Refresh versions",false,()->{startup.refresh(true);createInstance(true,false);});PhoneUi.button(content,"Create instance from Mojang versions",true,this::createInstance);PhoneUi.button(content,"Browse all official versions",false,()->createInstance(false,false));PhoneUi.button(content,"Browse official snapshots",false,()->{if(!settings.snapshotsEnabled()){message("Enable snapshots in Settings first.");return;}createInstance(false,true);});}
    private void createInstance(){createInstance(false,false);}
    private void changeVersion(){if(selected()!=null&&NativeOperations.activeInstance(selected().optString("id"))||runtimeScreen!=null&&runtimeScreen.isBusy()){message("Pause installation before changing this runtime.");return;}instanceEditor.open(false,true);}
    private void changeLoader(){if(selected()!=null&&NativeOperations.activeInstance(selected().optString("id"))||runtimeScreen!=null&&runtimeScreen.isBusy()){message("Pause installation before changing this runtime.");return;}instanceEditor.open(false,false);}
    private void createInstance(boolean force,boolean snapshots){if(force&&startup!=null)startup.refresh(true);instanceEditor.open(true,true);}
    private void mods(){LinearLayout body=new LinearLayout(this);body.setOrientation(1);content.addView(body);contentScreen.show(body,page.equals("Modpacks"));}
    private void servers(){PhoneUi.heading(content,"My SPUDZWARE Servers");LinearLayout list=PhoneUi.card(content);PhoneUi.text(list,"Loading existing ServerPC routes…",15,PhoneUi.MUTED);PhoneUi.button(content,"Cancel server request",false,()->{HostHttp directory=directoryHttp;if(directory!=null)directory.cancel();});PhoneUi.button(content,"Refresh server list",false,()->navigate("Servers"));PhoneUi.button(content,"Connect SPUDZWARE account",false,()->navigate("Account"));PhoneUi.button(content,"Open Local Hosting",true,()->navigate("Host"));worker.execute(()->{try{JSONArray servers;try(HostHttp http=new HostHttp()){directoryHttp=http;servers=LauncherServices.servers(serviceAccount,http);}finally{directoryHttp=null;}runOnUiThread(()->{if(closed||!page.equals("Servers"))return;list.removeAllViews();if(servers.length()==0)PhoneUi.text(list,"No SPUDZWARE server routes in this account.",16,PhoneUi.MUTED);for(int i=0;i<servers.length();i++){JSONObject server=servers.optJSONObject(i);PhoneUi.heading(list,server.optString("name"));PhoneUi.text(list,server.optString("state")+" · "+server.optString("hostname"),15,PhoneUi.MUTED);PhoneUi.button(list,"Copy server address",false,()->((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SPUDZWARE server",server.optString("hostname"))));}});}catch(Exception e){runOnUiThread(()->{if(!closed&&page.equals("Servers")){list.removeAllViews();PhoneUi.text(list,e.getMessage()==null?"SPUDZWARE service unavailable; existing instances remain accessible.":e.getMessage(),15,PhoneUi.MUTED);}});}});}
    private void back(){if(opening.waiting()){openStartupAccount();return;}if(page.equals("Host")&&host.back())return;if(!history.isEmpty()){String previous=history.removeLast();host.hide();contentScreen.hide();catalog.cancel();cancelServiceLogin();HostHttp directory=directoryHttp;if(directory!=null)directory.cancel();page=previous;render();return;}if(!page.equals("Home")){navigate("Home");history.clear();return;}moveTaskToBack(true);}
    @Override protected void onSaveInstanceState(Bundle state){contentScreen.save(state);state.putString("page",page);state.putString("imageTarget",imageTarget);state.putString("exportInstance",exportInstance);state.putString("exportWorld",exportWorld);super.onSaveInstanceState(state);}
    public void openDownloads(){navigate("Downloads");}
    private void prepareGame(){if(runtimeScreen==null){message(runtimeProblem);return;}runtimeScreen.primarySelected();}
    private void appSettings(){LinearLayout body=PhoneUi.form(this);PhoneUi.heading(body,"SPUDZWARE Settings");Switch discord=new Switch(this);discord.setText("Show SPUDZWARE Mobile on Discord");discord.setTextColor(PhoneUi.MUTED);discord.setChecked(PhoneDiscordPresence.enabled(this));discord.setOnCheckedChangeListener((b,on)->PhoneDiscordPresence.enabled(this,on));body.addView(discord);PhoneUi.text(body,"Uses the signed-in Discord app on this phone. No extra sign-in is needed.",12,PhoneUi.MUTED);PhoneUi.button(body,"Check for launcher updates",false,()->updater.showSettings());Switch snapshots=new Switch(this);snapshots.setText("Enable official Minecraft snapshots");snapshots.setChecked(settings.snapshotsEnabled());snapshots.setOnCheckedChangeListener((button,enabled)->settings.snapshotsEnabled(enabled));body.addView(snapshots);PhoneUi.button(body,"Touch control layouts",false,()->startActivity(new Intent(this,TouchControlsActivity.class)));PhoneUi.button(body,"Controller profiles",false,()->PhoneControllerProfiles.show(this));PhoneUi.button(body,"Customize instance",false,()->{JSONObject item=selected();if(item!=null)profileImage(item);});PhoneUi.button(body,"Minecraft Runtime",false,()->{if(runtimeScreen!=null)runtimeScreen.show();});PhoneUi.button(body,"Advanced",false,this::advancedSettings);new AlertDialog.Builder(this).setView(PhoneUi.scrolled(this,body)).setPositiveButton("Close",null).show();}
    private void downloadsPage(){PhoneUi.heading(content,"Downloads");try{JSONArray jobs=NativeOperations.list(getFilesDir());for(int n=0;n<jobs.length();n++)contentScreen.operationCard(content,jobs.getJSONObject(n));
        JSONArray all=instances.read();for(int n=0;n<all.length();n++){JSONObject instance=all.getJSONObject(n);JSONObject journal=runtimeScreen==null?null:runtimeScreen.runtime.progressSnapshot(instance);if(journal==null)continue;boolean covered=false;for(int j=0;j<jobs.length();j++){JSONObject op=jobs.getJSONObject(j);if(op.optString("kind").equals("modpack")&&op.optString("instanceId").equals(instance.optString("id"))&&(op.optBoolean("workerActive")||op.optLong("ended")>=journal.optLong("started")))covered=true;}if(covered)continue;LinearLayout card=PhoneUi.card(content);PhoneUi.heading(card,instance.optString("name"));PhoneUi.text(card,SpudzwareMinecraftRuntime.progressLabel(journal)+" · "+journal.optInt("completedSteps")+" / "+journal.optInt("totalSteps")+" components",15,PhoneUi.MUTED);JSONObject d=journal.optJSONObject("downloads");if(d!=null)PhoneUi.text(card,RuntimeStorage.bytes(d.optLong("received"))+" over network · "+d.optInt("reusedFiles")+" reused files",14,PhoneUi.MUTED);if(journal.optBoolean("workerActive")){PhoneUi.actionRow(card,"Pause",()->{SpudzwareMinecraftRuntime.controlInstallation(instance.optString("id"),true);render();},"Cancel",()->{SpudzwareMinecraftRuntime.controlInstallation(instance.optString("id"),false);render();});}
        PhoneUi.button(card,"View technical details",false,()->new AlertDialog.Builder(this).setTitle("Installation details").setMessage(journal.toString()).setPositiveButton("Close",null).show());PhoneUi.button(card,"Open instance",false,()->{try{instances.select(instance.getString("id"));if(runtimeScreen!=null)runtimeScreen.primarySelected();}catch(Exception e){message("Select this instance from Instances.");}});}
    }catch(Exception e){message("Installation history is unavailable. Your instances remain intact.");}}
    private void advancedSettings(){LinearLayout body=PhoneUi.form(this);PhoneUi.heading(body,"Advanced");PhoneUi.button(body,"Downloads",false,()->{navigate("Downloads");});PhoneUi.button(body,"Developer Mode: "+(settings.developerMode()?"On":"Off"),false,()->{settings.developerMode(!settings.developerMode());advancedSettings();});PhoneUi.button(body,"Device diagnostics",false,()->message(hardware==null?"Device diagnostics unavailable.":hardware.toString()));PhoneUi.button(body,"Runtime licenses",false,()->{try(java.io.InputStream in=getAssets().open("runtime/licenses/NOTICES.txt")){java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);message(out.toString("UTF-8"));}catch(Exception e){message("License notices unavailable.");}});if(BuildConfig.DEBUG&&settings.developerMode())PhoneUi.button(body,"Developer Microsoft setup",false,this::developerSetup);new AlertDialog.Builder(this).setTitle("Advanced").setView(PhoneUi.scrolled(this,body)).setPositiveButton("Close",null).show();}
    @Override public void onBackPressed(){back();}
    private InstanceArtwork.Profile addInstanceImage(LinearLayout parent,JSONObject item,int size){InstanceArtwork.Profile image=new InstanceArtwork.Profile(this,instances,item);parent.addView(image,new LinearLayout.LayoutParams(PhoneUi.dp(this,size),PhoneUi.dp(this,size)));return image;}
    private void profileImage(JSONObject item){
        LinearLayout body=PhoneUi.form(this);
        InstanceArtwork.Profile preview=addInstanceImage(body,item,160);
        EditText name=PhoneUi.input(body,"Instance name",item.optString("name"),false);name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(64)});
        PhoneUi.button(body,"Save name",true,()->{try{String text=name.getText().toString().trim();if(text.isEmpty())throw new IllegalArgumentException("Enter an instance name.");JSONObject current=instances.get(item.getString("id"));current.put("name",text);instances.replace(item.getString("id"),current);item.put("name",text);render();message("Instance name saved.");}catch(Exception error){message(error.getMessage());}});
        PhoneUi.text(body,"Choose original SPUDZWARE artwork or upload your own PNG, JPEG or WEBP. Your choice stays with this instance.",15,PhoneUi.MUTED);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Customize instance").setView(PhoneUi.scrolled(this,body)).setPositiveButton("Close",null).create();
        for(int row=0;row<(BuiltinArtwork.IDS.length+1)/2;row++){
            LinearLayout options=new LinearLayout(this);body.addView(options);
            for(int col=0;col<2;col++){
                final int index=row*2+col;if(index>=BuiltinArtwork.IDS.length)break;LinearLayout choice=PhoneUi.form(this);
                options.addView(choice,new LinearLayout.LayoutParams(0,-2,1));
                ImageView thumbnail=new ImageView(this);thumbnail.setImageBitmap(BuiltinArtwork.image(this,BuiltinArtwork.IDS[index]));thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);thumbnail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                choice.addView(thumbnail,new LinearLayout.LayoutParams(-1,PhoneUi.dp(this,84)));
                PhoneUi.button(choice,BuiltinArtwork.LABELS[index],false,()->{setProfileImage(item,"builtin:"+BuiltinArtwork.IDS[index]);preview.refresh();});
            }
        }
        PhoneUi.button(body,"UPLOAD IMAGE",true,()->{imageTarget=item.optString("id");Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/png","image/jpeg","image/webp"});try{startActivityForResult(intent,731);dialog.dismiss();}catch(Exception e){message("Picture picker unavailable. You can still select a built-in image.");}});
        PhoneUi.button(body,"USE MODPACK ARTWORK",false,()->{setProfileImage(item,"pack");preview.refresh();});
        PhoneUi.button(body,"RESET TO DEFAULT",false,()->{setProfileImage(item,"default");preview.refresh();});
        dialog.show();
    }
    private void setProfileImage(JSONObject item,String mode){try{InstanceArtwork.mode(instances,item.getString("id"),mode);render();message("Instance image saved.");}catch(Exception e){message("The image could not be saved. Your instance is unchanged.");}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==PhoneWorldExport.REQUEST){
            String id=exportInstance, name=exportWorld;
            exportInstance=exportWorld="";
            if(result==RESULT_OK && data!=null && data.getData()!=null && !id.isEmpty()){
                Uri destination=data.getData();
                worker.execute(()->{
                    try {
                        PhoneWorldExport.export(this,instances,id,name,destination);
                        message("World exported.");
                    } catch(Exception error) {
                        message("World export did not finish. "+error.getMessage());
                    }
                });
            }
            return;
        }
        if(contentScreen.result(request,result,data))return;if(request==731){String id=imageTarget;imageTarget="";if(result==RESULT_OK&&data!=null&&data.getData()!=null&&!id.isEmpty()){Uri picture=data.getData();worker.execute(()->{try{InstanceArtwork.choose(this,instances,id,picture);runOnUiThread(()->{if(!closed){render();message("Instance image saved.");}});}catch(Exception e){message(e.getMessage());}});}return;}host.result(request,result,data);}
    public boolean allowLauncherPlay(){return updater==null||updater.allowPlay();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(intent.getBooleanExtra("openHost",false))navigate("Host");}
    private void startupChanged(){if(closed||startup==null)return;if(serviceStatus!=null){PhoneHomeStyle.service(serviceStatus,startup.connection.label(),startup.connection.state()==ServiceConnection.State.CONNECTED);}String[] lines=startup.lines();for(int i=0;i<Math.min(lines.length,startupRows.size());i++)startupRows.get(i).setText(lines[i]);}
    private void startupDetails(){if(startup==null)return;LinearLayout body=PhoneUi.form(this);PhoneUi.heading(body,"Application connection");for(String line:startup.lines())PhoneUi.text(body,line,14,PhoneUi.MUTED);PhoneUi.text(body,ProductionConfig.API_ORIGIN,12,PhoneUi.MUTED);PhoneUi.button(body,"Retry SPUDZWARE services",true,startup.connection::retry);PhoneUi.button(body,"Refresh versions",false,()->startup.refresh(true));new AlertDialog.Builder(this).setView(PhoneUi.scrolled(this,body)).setPositiveButton("Close",null).show();}
    @Override protected void onResume(){super.onResume();foreground=true;if(openingScreen!=null)openingScreen.foreground(true);if(auth!=null)auth.phoneForeground(true);if(updater!=null)updater.resume();if(startup!=null)startup.resume();if(runtimeScreen!=null)runtimeScreen.refresh(true);}
    @Override protected void onPause(){foreground=false;if(openingScreen!=null)openingScreen.foreground(false);if(auth!=null)auth.phoneForeground(false);if(startup!=null)startup.pause();super.onPause();}
    @Override protected void onDestroy(){closed=true;if(openingScreen!=null)openingScreen.close();if(updater!=null)updater.close();if(instanceEditor!=null)instanceEditor.close();if(runtimeScreen!=null)runtimeScreen.close();if(startup!=null)startup.close();cancelServiceLogin();ui.removeCallbacksAndMessages(null);host.close();contentScreen.close();catalog.close();HostHttp directory=directoryHttp;if(directory!=null)directory.cancel();serviceAccount.close();auth.close();worker.shutdownNow();super.onDestroy();}
}
