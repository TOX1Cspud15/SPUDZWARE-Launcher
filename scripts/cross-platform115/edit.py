from pathlib import Path
import shutil
R=Path('D:/SPUDZWARE/New')
B=R/'Reports/cross-platform115/before'
def edit(path,old,new):
    p=R/path;s=p.read_text(encoding='utf-8');assert old in s,path+' missing match'
    backup=B/path
    if not backup.exists():backup.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,backup)
    p.write_text(s.replace(old,new),encoding='utf-8',newline='\n')

edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeFiles.java',
 'protected RuntimeFiles newWorker(){return new RuntimeFiles(cache,null,assets);}',
 'protected RuntimeFiles newWorker(){return new RuntimeFiles(cache,null,http,assets);}')
# Child workers share the parent pool; closing a worker must not cancel siblings or evict their sockets.
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeFiles.java',
 '@Override public void close(){cancel();http.dispatcher().cancelAll();http.connectionPool().evictAll();}',
 '@Override public void close(){cancel();}')

edit('native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java',
 'if(d!=null)textLimit(c,RuntimeStorage.bytes(d.optLong("received"))+" over network · "+d.optInt("reusedFiles")+" verified cached files reused",88,y+63,18,MUTED,1050);',
 'textLimit(c,TransferPresentation.summary(job,System.currentTimeMillis()),88,y+63,18,MUTED,1050);')
edit('native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java',
 'textLimit(c,"SPUDZWARE selects the pack\'s Minecraft and loader versions automatically.",88,341,20,MUTED,1090);',
 '''JSONObject estimate=review.optJSONObject("performanceReview");
                textLimit(c,estimate==null?"Pack estimate unavailable":("Pack content: "+RuntimeStorage.bytes(estimate.optLong("downloadBytes"))+(estimate.optInt("unknownSizes")>0?" + unknown files":"")+" · "+estimate.optInt("modCount")+" mods · estimated Java RAM "+estimate.optInt("ramLowMiB")+"–"+estimate.optInt("ramHighMiB")+" MiB"),88,341,18,VIOLET,1090);''')
edit('native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java',
 'button(c,95,"OPTIONAL FILES: "+(review.optBoolean("includeOptionalFiles")?"INCLUDED":"EXCLUDED"),88,402,1096,44,false);',
 '''button(c,95,"OPTIONAL FILES: "+(review.optBoolean("includeOptionalFiles")?"INCLUDED":"EXCLUDED"),88,402,676,44,false);
                button(c,64515,"PERFORMANCE CHECK",780,402,404,44,false);''')
edit('native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java',
 'switch(action){case 93:',
 '''switch(action){case 64515:try{JSONObject estimate=PackPreflight();JSONArray warnings=estimate.getJSONArray("warnings");StringBuilder detail=new StringBuilder("Estimated Java RAM: "+estimate.optInt("ramLowMiB")+"–"+estimate.optInt("ramHighMiB")+" MiB. This is a rough pack-size estimate, not a benchmark or a device compatibility guarantee. Leave memory for Quest OS.\\n\\n");for(int n=0;n<warnings.length();n++)detail.append("• ").append(warnings.getString(n)).append("\\n");detail.append("\\nExact artifact checks still run during installation. Extra runtime downloads and extracted files need additional storage.");new android.app.AlertDialog.Builder(this).setTitle("Quest pack performance check").setMessage(detail.toString()).setPositiveButton("Back to review",null).show();}catch(Exception e){notice="Estimate unavailable: "+RuntimeLog.safe(e.getMessage());}break;case 93:''')
edit('native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java',
 'private void contentPage(Canvas c){',
 '''private JSONObject PackPreflight() throws Exception {return PackPerformanceReview.inspect(review);}
    private void contentPage(Canvas c){''')
edit('native/shared/src/main/java/net/spudzware/nativecore/NativeCatalog.java',
 '.put("existingPackInstances",existing).put("packRequirements",req);',
 '.put("existingPackInstances",existing).put("packRequirements",req).put("performanceReview",PackPreflight.inspect(req,false));')

# Add inventory-related options only when the installed Vivecraft actually declares them.
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/vr/QuestQuickSettings.java',
 '"FREEMOVE_MODE","FORCE_STANDING_FREE_MOVE","REVERSE_HANDS","ANALOG_MOVEMENT"',
 '"FREEMOVE_MODE","FORCE_STANDING_FREE_MOVE","REVERSE_HANDS","ANALOG_MOVEMENT",\n            "GUI_SCALE","GUI_DISTANCE","MENU_ALWAYS_FOLLOW_FACE","GUI_OCCLUSION"')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/vr/VrArchivePort.java',
 'quest-session-4041-v3-radial-actions-v1', 'quest-session-4041-v3-radial-actions-v2-inventory')

# Do not rebuild and walk the full view tree twenty times each second when the input mode did not change.
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'clock.postDelayed(this,50)', 'clock.postDelayed(this,100)')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'mode();\n    }\n    private void toggle', 'mode(true);\n    }\n    private void toggle')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'private void mode(){boolean now=inWorld();if(now!=world){reset();world=now;}for(Map.Entry<String,Button> e:controls.entrySet())e.getValue().setVisibility(world||e.getKey().equals("Pause")?VISIBLE:GONE);}',
 '''private void mode(){mode(false);}
    private void mode(boolean force){boolean now=inWorld();if(!force&&now==world)return;reset();world=now;for(Map.Entry<String,Button> e:controls.entrySet()){String key=e.getKey();boolean menu=key.startsWith("Menu ");e.getValue().setVisibility(menu?!world?VISIBLE:GONE:world||key.equals("Pause")?VISIBLE:GONE);}}
    private void menuButton(String name,String label,int left,int top,int key){Button b=new Button(getContext());b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setContentDescription(label);b.setAlpha(.85f);LayoutParams p=new LayoutParams(dp(88),dp(44));p.leftMargin=left;p.topMargin=top;addView(b,p);controls.put("Menu "+name,b);b.setOnTouchListener((v,e)->{int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN)input.key(key,true);if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)input.key(key,false);return true;});}''')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'mode(true);\n    }',
 '''menuButton("split","Split / place one",dp(8),getHeight()-dp(54),-2);
        menuButton("quick","Quick move",dp(104),getHeight()-dp(54),340);
        mode(true);
    }''')
# -2 is local-only right mouse, never passed as a GLFW key.
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'if(a==MotionEvent.ACTION_DOWN)input.key(key,true);if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)input.key(key,false);',
 'if(a==MotionEvent.ACTION_DOWN){if(key==-2)input.mouse(1,true);else input.key(key,true);}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){if(key==-2)input.mouse(1,false);else input.key(key,false);}')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'sneak=sprint=false;for(String key:',
 'if(input!=null){input.key(340,false);input.mouse(1,false);}sneak=sprint=false;for(String key:')

# A non-world cursor tap remains left click; holding Quick move then tapping invokes Java shift-click.
# Sharing and update review use the existing transactional/export backends.
edit('src/components/ModReview.tsx','title="Good things work better together."','title="Review changes before installing"')
edit('src/components/ModReview.tsx','{item.version.id}>','{item.version.id}>') if False else None
edit('src/components/ModReview.tsx','<div className="plan-icon">', '<div className="plan-icon">') if False else None
edit('src/components/ModReview.tsx','<div className="review-list">', '''<div className="review-list">
        <div><span>Compatibility</span><strong>Minecraft {instance?.minecraft} · {instance?.loader}</strong></div>
        {plan.items.map(item=>{const old=instance?.mods.find(m=>m.project_id===item.version.project_id);return <div key={item.version.id}><span>{old?"Update":"Add dependency / mod"}: {item.version.name??item.version.project_id}</span><strong>{old?`${old.version} → `:""}{item.version.version_number}</strong></div>;})}''')
edit('src/components/ModManager.tsx','<Button onClick={() => void importLocal()}>', '''<Button onClick={() => app.navigate("instance", i.id, "overview")}><ShieldCheck size={15}/>Restore snapshot</Button>
          <Button onClick={() => void importLocal()}>''')
edit('src/pages/InstancePage.tsx','title="Export modpack"','title="Share this setup with a friend"')
edit('src/pages/InstancePage.tsx','<Note>Configuration and options are included after filtering likely private information. Review the exported files before sharing.</Note>',
 '''<div className="review-list"><div><span>Minecraft</span><strong>{i.minecraft}</strong></div><div><span>Loader</span><strong>{i.loader} {i.loader_version}</strong></div><div><span>Managed content</span><strong>{i.mods.length} files</strong></div></div><ol className="share-steps"><li>Export the recommended .mrpack file.</li><li>Send that file to your friend.</li><li>On their PC, open Library → Import modpack and select it.</li><li>Review the files, install, then sign in with their own Minecraft account.</li></ol><Note>Configuration and options are filtered for likely private information. Review them before sharing. Accounts, passwords and worlds are excluded. Local-only files may need separate permission and a bundled export.</Note>''')
edit('src/pages/InstancePage.tsx','"Exporting modpack"','"Exporting shared setup"')
# Every hidden panel stops rendering/polling; network jobs and game monitoring remain owned by the backend.
edit('src/lib/background-work.ts','const hidden = () => enabled && document.visibilityState === "hidden";',
 'const hidden = () => document.visibilityState === "hidden";')
print('Applied cross-platform feature changes; preserved original files in',B)
