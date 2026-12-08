package net.spudzware.launcher.mobile;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.loader.LoaderMetadata;
import org.json.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Touch-native configuration wizard. Resolving and applying never download the game. */
public final class InstanceEditor implements AutoCloseable {
    private final Activity activity;
    private final NativeInstances instances;
    private final NativeCatalog catalog;
    private final Supplier<JSONObject> selected;
    private final Runnable changed;
    private final NativeSettings settings;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private AlertDialog dialog;
    private LinearLayout body;
    private JSONObject original,official,draft;
    private JSONArray options=new JSONArray();
    private String loader="",loaderVersion="",name="My Minecraft",error="";
    private boolean creating,closed,busy;
    private int epoch;

    public InstanceEditor(Activity activity,NativeInstances instances,NativeCatalog catalog,NativeSettings settings,
                          Supplier<JSONObject> selected,Runnable changed){
        this.activity=activity;this.instances=instances;this.catalog=catalog;this.settings=settings;this.selected=selected;this.changed=changed;
    }
    private interface Job {void run()throws Exception;}
    private void work(String label,Job job,Runnable done){
        busy=true;int request=++epoch;body.removeAllViews();PhoneUi.heading(body,label);
        ProgressBar progress=new ProgressBar(activity);body.addView(progress);PhoneUi.text(body,"Your current instance stays unchanged until Apply.",15,PhoneUi.MUTED);
        worker.submit(()->{try{job.run();ui.post(()->{if(closed||request!=epoch||!dialog.isShowing())return;busy=false;done.run();});}
            catch(Exception problem){ui.post(()->{if(closed||request!=epoch||!dialog.isShowing())return;busy=false;body.removeAllViews();PhoneUi.heading(body,"Configuration needs attention");PhoneUi.text(body,problem.getMessage()==null?"Metadata unavailable. Try again.":problem.getMessage(),16,DesignTokens.WARNING);PhoneUi.button(body,"Back to loader choices",false,this::loaderPage);PhoneUi.button(body,"Choose Minecraft version",false,this::versions);});}});
    }
    public void open(boolean create,boolean version){
        if(closed)return;if(dialog!=null)dialog.dismiss();creating=create;original=create?null:selected.get();
        if(!create&&original==null)return;
        loader=original==null?"vanilla":original.optString("loader","vanilla");loaderVersion=original==null?"":original.optString("loaderVersion");error="";
        name=original==null?"My Minecraft":original.optString("name");body=PhoneUi.form(activity);
        dialog=new AlertDialog.Builder(activity).setTitle(create?"Create new instance":"Instance configuration")
            .setView(PhoneUi.scrolled(activity,body)).setNegativeButton("Cancel",null).create();
        dialog.setOnDismissListener(d->{epoch++;busy=false;catalog.cancel();});dialog.show();
        if(create||version)versions();else resolveVersion(original.optString("minecraftVersion"));
    }
    private void versions(){
        final JSONArray[] rows={null};work("Loading known Minecraft versions…",()->rows[0]=catalog.officialVersions(false,settings.snapshotsEnabled()),()->{
            body.removeAllViews();PhoneUi.heading(body,"Choose Minecraft version");
            PhoneUi.text(body,"Recommended",14,PhoneUi.VIOLET);
            String latest=catalog.latestRelease();for(int i=0;i<rows[0].length();i++)if(rows[0].optJSONObject(i).optString("id").equals(latest)){
                JSONObject row=rows[0].optJSONObject(i);PhoneUi.button(body,"Minecraft "+latest+" · latest release",false,()->resolveVersion(row.optString("id")));break;
            }
            PhoneUi.text(body,"Phone version choices",14,PhoneUi.VIOLET);JSONArray phoneChoices=PhoneVersionChoices.available(rows[0]);for(int n=0;n<phoneChoices.length();n++){String version=phoneChoices.optJSONObject(n).optString("id");if(version.equals(latest))continue;PhoneUi.button(body,"Minecraft "+version,false,()->resolveVersion(version));}PhoneUi.text(body,"All official versions",14,PhoneUi.VIOLET);
            Spinner picker=new Spinner(activity);picker.setContentDescription("Minecraft version");String[] labels=new String[rows[0].length()];for(int i=0;i<labels.length;i++)labels[i]=rows[0].optJSONObject(i).optString("id")+" · "+rows[0].optJSONObject(i).optString("type");
            picker.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,labels));body.addView(picker);
            if(original!=null)for(int i=0;i<labels.length;i++)if(rows[0].optJSONObject(i).optString("id").equals(original.optString("minecraftVersion")))picker.setSelection(i);
            if(creating){EditText title=PhoneUi.input(body,"Instance name",name,false);title.setContentDescription("Instance name");PhoneUi.button(body,"NEXT · Choose loader",true,()->{name=title.getText().toString().trim();if(name.isEmpty()||name.length()>64){title.setError("Choose 1–64 characters");return;}JSONObject row=rows[0].optJSONObject(picker.getSelectedItemPosition());if(row!=null)resolveVersion(row.optString("id"));});}
            else PhoneUi.button(body,"NEXT · Check compatible loaders",true,()->{JSONObject row=rows[0].optJSONObject(picker.getSelectedItemPosition());if(row!=null)resolveVersion(row.optString("id"));});
            PhoneUi.text(body,"Only versions from the official resolver are listed. A loader must be available for your chosen version.",14,PhoneUi.MUTED);
        });
    }
    private JSONObject option(String type){for(int i=0;i<options.length();i++)if(type.equals(options.optJSONObject(i).optString("type")))return options.optJSONObject(i);return null;}
    private void resolveVersion(String version){
        error="";work("Checking loaders for Minecraft "+version+"…",()->{
            JSONArray rows=catalog.officialVersions(false,settings.snapshotsEnabled());official=null;for(int i=0;i<rows.length();i++)if(version.equals(rows.getJSONObject(i).optString("id")))official=rows.getJSONObject(i);
            if(official==null)throw new IllegalStateException("This version is not in the current known version resolver.");options=catalog.loaderAvailability(version);
            JSONObject current=option(loader);if(current==null||!current.optBoolean("upstreamAvailable")){error="This loader is not available for Minecraft "+version+". Choose another loader.";loaderVersion="";}
            else if(loader.equals("vanilla"))loaderVersion="";
            else {JSONArray versions=current.optJSONArray("versions");try{loaderVersion=LoaderMetadata.choose(versions,loaderVersion);}catch(Exception incompatible){loaderVersion=LoaderMetadata.choose(versions,"");}}
        },this::loaderPage);
    }
    private void chooseLoader(String type){
        if(busy)return;loader=type;error="";JSONObject item=option(type);
        try{if(item==null||!item.optBoolean("upstreamAvailable"))throw new IllegalStateException("This loader is not available for Minecraft "+official.optString("id")+".");loaderVersion=type.equals("vanilla")?"":LoaderMetadata.choose(item.getJSONArray("versions"),"");}
        catch(Exception problem){loaderVersion="";error=problem.getMessage();}loaderPage();
    }
    private void loaderPage(){
        if(official==null){versions();return;}body.removeAllViews();PhoneUi.heading(body,"Change loader");
        PhoneUi.text(body,"Minecraft "+official.optString("id")+" · Select, review, apply",16,PhoneUi.MUTED);
        for(String type:ContentPolicy.LOADERS){JSONObject item=option(type);boolean active=type.equals(loader),available=item!=null&&item.optBoolean("upstreamAvailable");
            Button button=PhoneUi.button(body,(active?"✓  ":"")+type.toUpperCase(java.util.Locale.ROOT)+(item!=null&&item.optBoolean("recommended")?" · Recommended":"")+"\n"+(item==null?"Unavailable":item.optString("status")),active,()->chooseLoader(type));button.setContentDescription("Choose "+type+(active?", selected":""));button.setEnabled(available);button.setTextSize(16);button.setLayoutParams(new LinearLayout.LayoutParams(-1,PhoneUi.dp(activity,76)));
        }
        if(!error.isEmpty())PhoneUi.text(body,error,16,DesignTokens.WARNING);
        JSONObject chosen=option(loader);boolean valid=chosen!=null&&chosen.optBoolean("upstreamAvailable");
        if(valid&&!loader.equals("vanilla")){
            PhoneUi.text(body,"Loader version",15,PhoneUi.VIOLET);JSONArray versions=chosen.optJSONArray("versions");Spinner picker=new Spinner(activity);
            String[] labels=new String[versions.length()];int selectedAt=0;for(int i=0;i<labels.length;i++){JSONObject row=versions.optJSONObject(i);labels[i]=row.optString("version")+(row.optBoolean("stable")?" · Stable":" · Prerelease");if(row.optString("version").equals(loaderVersion))selectedAt=i;}
            picker.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,labels));picker.setContentDescription("Loader version");body.addView(picker);picker.setSelection(selectedAt);
            picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int at,long id){loaderVersion=versions.optJSONObject(at).optString("version");}});
        }
        PhoneUi.button(body,"NEXT · Review changes",true,this::review).setEnabled(valid&&(loader.equals("vanilla")||!loaderVersion.isEmpty()));
        PhoneUi.button(body,"Change Minecraft version",false,this::versions);
    }
    private void review(){
        final String type=loader,version=loaderVersion;work("Resolving the selected runtime…",()->{
            JSONObject requirements=catalog.requirements(official),profile=null;
            JSONObject base=creating?NativeInstances.create(name,official.getString("id"),1536):original;
            boolean vr=base.optJSONObject("vr")!=null&&base.optJSONObject("vr").optBoolean("enabled");if(vr)profile=catalog.questRuntimeRecipe(official.getString("id"),type,version);
            draft=InstanceConfiguration.draft(base,official.getString("id"),type,version,profile,requirements.getInt("javaMajor"));
        },()->{
            body.removeAllViews();PhoneUi.heading(body,creating?"Review new instance":"Instance update");
            PhoneUi.fact(body,"Instance",draft.optString("name"),false);PhoneUi.fact(body,"Minecraft",draft.optString("minecraftVersion"),false);
            PhoneUi.fact(body,"Loader",draft.optString("loader").toUpperCase(java.util.Locale.ROOT)+" "+draft.optString("loaderVersion"),false);
            PhoneUi.fact(body,"Java","Java "+draft.optJSONObject("javaRuntime").optInt("majorVersion"),false);PhoneUi.fact(body,"Platform","Android · MobileGlues",false);
            PhoneUi.text(body,"Apply saves this configuration. Install is a separate reviewed action. Worlds, screenshots, mods, resource packs and settings are kept. Existing mods will be checked against the new runtime; changing Minecraft can affect worlds when played.",15,PhoneUi.MUTED);
            PhoneUi.button(body,creating?"CREATE INSTANCE":"APPLY CHANGES",true,()->work("Saving instance configuration…",()->{if(creating){instances.add(draft);instances.select(draft.getString("id"));}else InstanceConfiguration.apply(instances,original,draft);},()->{dialog.dismiss();changed.run();}));
            PhoneUi.button(body,"Back to loader",false,this::loaderPage);
        });
    }
    public void close(){closed=true;epoch++;worker.shutdownNow();if(dialog!=null)dialog.dismiss();}
}
