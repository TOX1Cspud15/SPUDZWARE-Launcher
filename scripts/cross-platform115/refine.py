from pathlib import Path
exec(Path(__file__).with_name('edit.py').read_text().split("edit('native/shared")[0])

edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'menuButton("split","Split / place one",dp(8),getHeight()-dp(54),-2);',
 '''menuButton("split","Place one: OFF",dp(8),getHeight()-dp(54),-2);
        Button split=controls.get("Menu split");split.setOnTouchListener(null);split.setOnClickListener(v->{boolean enabled=!split.isSelected();split.setSelected(enabled);split.setText(enabled?"Place one: ON":"Place one: OFF");gestures.menuButton(enabled?1:0);});
        Button keyboard=new Button(getContext());keyboard.setText("Keyboard");keyboard.setAllCaps(false);keyboard.setTextSize(12);keyboard.setFocusable(false);keyboard.setOnClickListener(v->org.libsdl.app.SDLActivity.reopenPhoneKeyboard());LayoutParams kp=new LayoutParams(dp(100),dp(44));kp.gravity=Gravity.TOP|Gravity.RIGHT;kp.topMargin=dp(6);kp.rightMargin=dp(6);addView(keyboard,kp);controls.put("Menu keyboard",keyboard);''')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'Button b=new Button(getContext());b.setText(label);',
 'Button b=new Button(getContext());b.setFocusable(false);b.setText(label);')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/TouchGameOverlay.java',
 'if(gestures!=null)gestures.cancel();',
 'if(gestures!=null){gestures.cancel();gestures.menuButton(0);}Button split=controls.get("Menu split");if(split!=null){split.setSelected(false);split.setText("Place one: OFF");}')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneTouchGestures.java',
 'private int move=-1,look=-1,menu=-1,hotbar=-1;',
 'private int move=-1,look=-1,menu=-1,hotbar=-1,menuButton=0,heldMenuButton=0;\n    public void menuButton(int button){menuButton=button==1?1:0;}')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneTouchGestures.java',
 'menu=id;input.absolute(x,y);input.mouse(0,true);',
 'menu=id;heldMenuButton=menuButton;input.absolute(x,y);input.mouse(heldMenuButton,true);')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneTouchGestures.java',
 'input.mouse(0,false);menu=-1;', 'input.mouse(heldMenuButton,false);menu=-1;')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneTouchGestures.java',
 'if(pulse[1])input.mouse(1,false);\n        manual.clear();',
 'if(pulse[1]||menu>=0&&heldMenuButton==1)input.mouse(1,false);\n        manual.clear();')
edit('native/shared/src/main/java/org/libsdl/app/SDLActivity.java',
 'public static void preparePhoneChat() {',
 '''public static void reopenPhoneKeyboard() {
        commandHandler.post(() -> {
            if (!phoneTextInput() || mTextEdit == null || !mTextEdit.phoneInputActive()) return;
            commandHandler.removeCallbacks(hidePhoneText);
            mTextEdit.setFocusableInTouchMode(true);
            mTextEdit.requestFocus();
            InputMethodManager imm=(InputMethodManager)getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.showSoftInput(mTextEdit,InputMethodManager.SHOW_IMPLICIT);
        });
    }
    public static void preparePhoneChat() {''')
edit('native/shared/src/main/java/org/libsdl/app/PhoneTextConnection.java',
 'int cursor = Math.max(0, Selection.getSelectionEnd(pending));',
 'int cursor = Math.max(0, Math.min(pending.length(), Selection.getSelectionEnd(pending)));')
edit('native/shared/src/main/java/org/libsdl/app/PhoneTextConnection.java',
 'boolean down = action == KeyEvent.ACTION_DOWN;\n        int unicode',
 '''boolean down = action == KeyEvent.ACTION_DOWN;
        if (event.getKeyCode() == KeyEvent.KEYCODE_DEL && getEditable().length() > 0) {
            if (down) deleteSurroundingTextInCodePoints(1, 0);
            return true;
        }
        int unicode''')

edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeFiles.java',
 'for(int hop=0;hop<7;hop++){', 'int networkRetries=0;\n        for(int hop=0;hop<9;hop++){')
edit('native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeFiles.java',
 'move(partial,result);resume.delete();if(progress!=null)progress.transfer(pin,network,result.length(),false,true);return result;\n            } finally {active=null;}',
 '''move(partial,result);resume.delete();if(progress!=null)progress.transfer(pin,network,result.length(),false,true);return result;
            } catch(java.net.SocketException | java.net.SocketTimeoutException | java.io.EOFException dropped) {
                check(deadline);if(networkRetries++>=2)throw new IOException("Connection interrupted. Resume reuses downloaded bytes.",dropped);
                if(progress!=null)progress.update("Reconnecting · keeping downloaded bytes",partial.length(),expected);
                Thread.sleep(250L*networkRetries);current=address;
            } finally {active=null;}''')

# This is an explicit user-facing GET retry; POSTs and other mutations are never replayed.
edit('native/android/src/main/java/net/spudzware/launcher/mobile/hosting/HostHttp.java',
 'return json(builder.build(),true);', 'return readWithRetry(builder.build(),true);')
edit('native/android/src/main/java/net/spudzware/launcher/mobile/hosting/HostHttp.java',
 'return json(new Request.Builder().url(url).header("User-Agent",USER_AGENT).build(),false);',
 'return readWithRetry(new Request.Builder().url(url).header("User-Agent",USER_AGENT).build(),false);')
edit('native/android/src/main/java/net/spudzware/launcher/mobile/hosting/HostHttp.java',
 'private JSONObject json(Request request,boolean service) throws Exception {',
 '''private JSONObject readWithRetry(Request request,boolean service)throws Exception {
        for(int attempt=0;;attempt++)try{return json(request,service);}catch(IOException e){
            if(cancelled||Thread.currentThread().isInterrupted()||!request.method().equals("GET")||attempt>=2||e instanceof ServiceError)throw e;
            Thread.sleep(300L*(attempt+1));
        }
    }
    private JSONObject json(Request request,boolean service) throws Exception {''')

edit('src/components/ModReview.tsx','{item.version.name??item.version.project_id}', '{item.name}')
edit('src/components/LogViewer.tsx','<p>{f.detail}</p>', '<p>{f.detail}</p>') if False else None
edit('src/lib/types.ts','export interface Finding {','export interface Finding {\n  evidence?: string;')
edit('src/components/LogViewer.tsx','<Note>\n            These findings',
 '''<div className="heading-actions"><Button onClick={()=>{setFindings(null);app.navigate("instance",i.id,"mods");}}>Review mods</Button><Button onClick={()=>{setFindings(null);app.navigate("instance",i.id,"settings");}}>Java & memory settings</Button><Button onClick={()=>void save()}>Save redacted log</Button></div>
          <Note>
            These findings''')
edit('crates/launcher-core/src/worlds.rs','if findings.is_empty() {\n            findings.push',
 '''for (pattern,title,detail) in [("MixinApplyError","A mod could not apply its game patch","Check the named mod's Minecraft and loader version. Review recent updates and restore a configuration snapshot if needed."),("Invalid session","Minecraft sign-in expired","Reconnect your Microsoft account in Accounts, then retry. Do not delete the instance."),("No space left on device","Storage is full","Free space on the instance drive, then repair the interrupted installation. Preserve saves and mods."),("There is insufficient memory for the Java Runtime Environment","Java could not reserve memory","Lower the instance memory allocation or close other apps before retrying.")] {
            if text.contains(pattern) {findings.push(json!({"title":title,"detail":detail,"confidence":"Likely"}));}
        }
        for finding in &mut findings {
            let evidence=text.lines().filter(|line| ["Exception","Error","Invalid session","No space left","insufficient memory"].iter().any(|p|line.contains(p))).take(2).map(|line|line.chars().take(220).collect::<String>()).collect::<Vec<_>>().join("\\n");
            finding["evidence"]=json!(redact(&evidence,&[]));
        }
        if findings.is_empty() {
            findings.push''')
print('Refinements applied')
