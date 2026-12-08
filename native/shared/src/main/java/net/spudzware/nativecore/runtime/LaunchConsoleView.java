package net.spudzware.nativecore.runtime;
import android.content.Context;import android.graphics.*;import android.view.*;import android.widget.*;import org.json.*;
/** Accessible flat fallback for the same runtime-owned spatial console/state. */
public final class LaunchConsoleView extends LinearLayout {
 private final TextView title,stage,console,metadata,error;private final ScrollView scroll;private final Button primary,retry,followButton,resume;private boolean follow=true;private String lastConsole="";
 public LaunchConsoleView(Context context,java.util.function.IntConsumer actions){super(context);setOrientation(VERTICAL);setPadding(24,14,24,14);setBackgroundColor(0xf2181424);
  title=text("SPUDZWARE · MINECRAFT LAUNCH",25);metadata=text("Preparing the selected instance",17);stage=text("Preparing launch",20);error=text("",15);error.setTextColor(0xffe1b6ff);
  scroll=new ScrollView(context);console=new TextView(context);console.setTextSize(14);console.setTextColor(0xffeee9f5);console.setTypeface(Typeface.MONOSPACE);console.setTextIsSelectable(true);scroll.addView(console);addView(scroll,new LayoutParams(-1,0,1));
  LinearLayout controls=new LinearLayout(context);addView(controls);primary=button(controls,"CANCEL",()->actions.accept(6200));followButton=button(controls,"PAUSE AUTO-SCROLL",()->{follow=!follow;followButtonText();});button(controls,"BOTTOM",()->{follow=true;followButtonText();scroll.fullScroll(FOCUS_DOWN);});button(controls,"EXPORT LOGS",()->actions.accept(6203));button(controls,"COPY ERROR",()->actions.accept(6204));retry=button(controls,"RETRY",()->actions.accept(6205));retry.setVisibility(GONE);resume=button(controls,"RESUME",()->actions.accept(6207));resume.setVisibility(GONE);button(controls,"QUIT SESSION",()->actions.accept(6208));
 }
 private void followButtonText(){followButton.setText(follow?"PAUSE AUTO-SCROLL":"RESUME AUTO-SCROLL");}
 private TextView text(String value,int size){TextView view=new TextView(getContext());view.setText(value);view.setTextSize(size);view.setTextColor(0xfff1edf7);view.setPadding(4,3,4,3);addView(view);return view;}
 private Button button(LinearLayout row,String label,Runnable action){Button button=new Button(getContext());button.setText(label);button.setTextSize(11);button.setTextColor(0xfff8f3ff);button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff69429b));button.setOnClickListener(v->action.run());row.addView(button,new LayoutParams(0,56,1));return button;}
 public void render(JSONObject value){JSONObject info=value.optJSONObject("session");if(info==null)info=new JSONObject();String state=value.optString("state");boolean terminal=value.optBoolean("terminal");
  title.setText(state.equals("GAME_SUSPENDED")?"MINECRAFT PAUSED":state.equals("GAME_RESUMING")?"RESUMING MINECRAFT...":state.equals("FAILED")?"MINECRAFT FAILED TO START":terminal?"MINECRAFT SESSION ENDED":state.equals("RUNNING")?"MINECRAFT RENDERING":"SPUDZWARE · LAUNCHING MINECRAFT…");metadata.setText(info.optString("instanceName")+" · Minecraft "+info.optString("minecraftVersion")+" · "+info.optString("loader")+" "+info.optString("loaderVersion")+" · Quest ARM64");JSONObject facets=value.optJSONObject("facets");stage.setText(value.optString("stage")+(facets==null?"":"\nJVM: "+facets.optString("JVM","PREPARING")+" · OpenXR: "+facets.optString("OpenXR","NOT REQUESTED")+" · Process: "+facets.optString("MinecraftProcess","OBSERVING")));
  error.setText(terminal?LaunchSession.failureText(value):"");
  String text=value.optString("console");if(!text.equals(lastConsole)){lastConsole=text;console.setText(text);if(follow)scroll.post(()->scroll.fullScroll(FOCUS_DOWN));}
  resume.setVisibility(!terminal&&state.equals("GAME_SUSPENDED")?VISIBLE:GONE);
  primary.setText(terminal?"RETURN TO LAUNCHER":state.equals("STOPPING")?"FORCE STOP…":value.optBoolean("jvmEntered")?"STOP MINECRAFT":"CANCEL");retry.setVisibility(terminal&&state.equals("FAILED")?VISIBLE:GONE);
 }
}
