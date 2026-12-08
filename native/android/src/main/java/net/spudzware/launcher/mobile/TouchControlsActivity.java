package net.spudzware.launcher.mobile;
import android.app.*;import android.os.Bundle;import android.view.*;import android.widget.*;import android.graphics.Color;import org.json.*;import net.spudzware.nativecore.runtime.TouchLayout;
/** Edits the same saved controls that the real game HUD reads, in normalized coordinates and dp. */
public final class TouchControlsActivity extends Activity {
    private FrameLayout board;private JSONArray layout=new JSONArray();private boolean dirty;private float density;
    private static final String[] PROFILES = {"Layout 1", "Layout 2", "Layout 3"};
    private TextView activeLayout;
    private int profile;
    @Override public void onCreate(Bundle state){super.onCreate(state);density=getResources().getDisplayMetrics().density;LinearLayout root=PhoneUi.form(this);root.setBackgroundColor(PhoneUi.BACK);setContentView(root);PhoneUi.text(root,"Touch buttons · Drag to move · Tap for size / opacity",16,Color.WHITE);PhoneUi.text(root,"Move anywhere on the left. Drag on the right to look. Tap to interact, hold a block to mine. Tap Minecraft hotbar slots directly. Sneak and Sprint toggle on/off.",13,PhoneUi.MUTED);board=new FrameLayout(this);board.setBackground(PhoneUi.surface(0xff1c1429,12,this));root.addView(board,new LinearLayout.LayoutParams(-1,0,1));activeLayout = PhoneUi.text(root, "", 14, PhoneUi.MUTED);
        PhoneUi.actionRow(root, "Switch layout", this::chooseProfile, "Practice", this::practice);
        PhoneUi.actionRow(root,"Save layout",this::save,"Reset defaults",()->{try{layout=TouchLayout.load(null,density);dirty=true;draw();}catch(Exception ignored){}});board.post(this::load);}
    private void load() {
        android.content.SharedPreferences settings = getSharedPreferences("controls", MODE_PRIVATE);
        int savedProfile = settings.getInt("layoutProfile", 0);
        profile = savedProfile >= 0 && savedProfile < PROFILES.length ? savedProfile : 0;
        try {
            layout = TouchLayout.load(settings.getString("layout", null), density);
            activeLayout.setText(PROFILES[profile] + " · Active");
            draw();
            dirty = false;
        } catch (Exception error) {
            Toast.makeText(this, "Could not load the saved layout.", Toast.LENGTH_LONG).show();
        }
    }

    private void chooseProfile() {
        new AlertDialog.Builder(this).setTitle("Switch touch layout")
            .setSingleChoiceItems(PROFILES, profile, (dialog, next) -> {
                dialog.dismiss();
                if (next == profile) return;
                if (!dirty) {
                    switchProfile(next);
                    return;
                }
                new AlertDialog.Builder(this).setTitle("Save changes to " + PROFILES[profile] + "?")
                    .setPositiveButton("Save and switch", (d, w) -> { if (save()) switchProfile(next); })
                    .setNegativeButton("Discard and switch", (d, w) -> switchProfile(next))
                    .setNeutralButton("Cancel", null).show();
            }).setNegativeButton("Cancel", null).show();
    }

    private void switchProfile(int next) {
        android.content.SharedPreferences settings = getSharedPreferences("controls", MODE_PRIVATE);
        try {
            String previous = settings.getString("layout", null);
            JSONArray selected = TouchLayout.load(settings.getString(profileKey(next), null), density);
            settings.edit().putString(profileKey(profile), previous)
                .putInt("layoutProfile", next).putString("layout", selected.toString()).apply();
            profile = next;
            layout = selected;
            activeLayout.setText(PROFILES[profile] + " · Active");
            draw();
            dirty = false;
        } catch (Exception error) {
            Toast.makeText(this, "Could not switch layouts.", Toast.LENGTH_LONG).show();
        }
    }

    private static String profileKey(int index) { return "touchLayout." + index; }

    private void practice() {
        try {
            JSONArray preview = captureLayout();
            FrameLayout area = new FrameLayout(this);
            area.setBackground(PhoneUi.surface(0xff201933, 12, this));
            TextView feedback = new TextView(this);
            feedback.setTextColor(Color.WHITE);
            feedback.setTextSize(16);
            feedback.setText("Hold Jump and drag to turn");
            feedback.setGravity(Gravity.CENTER);
            area.addView(feedback, new FrameLayout.LayoutParams(-1, -1));
            net.spudzware.nativecore.runtime.GameInput.Events previewEvents =
                new net.spudzware.nativecore.runtime.GameInput.Events() {
                    private boolean jumping;
                    private boolean turnedWhileJumping;
                    @Override public void key(int code, int action, int modifiers) {
                        if (code != 32) return;
                        jumping = action != 0;
                        if (jumping) turnedWhileJumping = false;
                        feedback.setText(jumping ? "Jump held · Drag to turn"
                            : turnedWhileJumping ? "You turned while holding Jump" : "Hold Jump and drag to turn");
                    }
                    @Override public void cursor(float x, float y) {
                        if (jumping) turnedWhileJumping = true;
                        feedback.setText(jumping ? "Jump held · Turning" : "Turning · Try holding Jump");
                    }
                    @Override public void mouse(int button, int action) {}
                    @Override public void scroll(double amount) {}
                    @Override public void character(char c) {}
                };
            area.addView(net.spudzware.nativecore.runtime.TouchGameOverlay.practice(this, preview, previewEvents),
                new FrameLayout.LayoutParams(-1, -1));
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Practice touch controls")
                .setView(area).setPositiveButton("Done", null).create();
            dialog.show();
            Window window = dialog.getWindow();
            if (window != null) window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                Math.round(getResources().getDisplayMetrics().heightPixels * .90f));
        } catch (Exception error) {
            Toast.makeText(this, "Could not open practice.", Toast.LENGTH_LONG).show();
        }
    }
    private void draw(){board.removeAllViews();for(int i=0;i<layout.length();i++){JSONObject row=layout.optJSONObject(i);if(!row.optString("name").equals("Move")&&!row.optString("name").equals("Hotbar"))control(row);}}
    private void control(JSONObject data){Button b=new Button(this);b.setText(data.optString("name"));b.setAllCaps(false);b.setSingleLine(true);b.setEllipsize(android.text.TextUtils.TruncateAt.END);int pad=Math.round(3*getResources().getDisplayMetrics().density);b.setPadding(pad,0,pad,0);b.setTextSize(11);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff493360));b.setAlpha((float)data.optDouble("opacity",.8));int size=Math.min(PhoneUi.dp(this,(float)data.optDouble("size",64)),Math.min(board.getWidth(),board.getHeight()));FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(size,size);p.leftMargin=(int)Math.min(board.getWidth()-size,data.optDouble("x")*board.getWidth());p.topMargin=(int)Math.min(board.getHeight()-size,data.optDouble("y")*board.getHeight());board.addView(b,p);b.setTag(data);b.setOnTouchListener(new View.OnTouchListener(){float x,y,sx,sy;boolean moved;public boolean onTouch(View v,MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){x=e.getRawX();y=e.getRawY();sx=b.getX();sy=b.getY();moved=false;return true;}if(a==MotionEvent.ACTION_MOVE){float dx=e.getRawX()-x,dy=e.getRawY()-y;moved|=Math.abs(dx)+Math.abs(dy)>PhoneUi.dp(TouchControlsActivity.this,5);b.setX(Math.max(0,Math.min(board.getWidth()-b.getWidth(),sx+dx)));b.setY(Math.max(0,Math.min(board.getHeight()-b.getHeight(),sy+dy)));dirty|=moved;return true;}if(a==MotionEvent.ACTION_UP&&!moved)edit(b);return true;}});}
    private void edit(Button b){LinearLayout form=PhoneUi.form(this);PhoneUi.text(form,"Size (40–180 dp)",14,PhoneUi.MUTED);SeekBar size=new SeekBar(this);size.setMax(140);size.setProgress(Math.round(b.getWidth()/density)-40);form.addView(size);PhoneUi.text(form,"Opacity",14,PhoneUi.MUTED);SeekBar opacity=new SeekBar(this);opacity.setMax(85);opacity.setProgress(Math.round(b.getAlpha()*100)-15);form.addView(opacity);new AlertDialog.Builder(this).setTitle(b.getText()+" · size / opacity").setView(form).setPositiveButton("Apply",(d,w)->{int px=PhoneUi.dp(this,40+size.getProgress());b.getLayoutParams().width=px;b.getLayoutParams().height=px;b.requestLayout();b.setAlpha((15+opacity.getProgress())/100f);dirty=true;}).setNegativeButton("Cancel",null).show();}
    private JSONArray captureLayout() throws JSONException {
        for (int i = 0; i < board.getChildCount(); i++) {
            View view = board.getChildAt(i);
            ((JSONObject) view.getTag()).put("x", view.getX() / Math.max(1, board.getWidth()))
                .put("y", view.getY() / Math.max(1, board.getHeight()))
                .put("size", view.getLayoutParams().width / density).put("unit", "dp").put("opacity", view.getAlpha());
        }
        return new JSONArray(layout.toString());
    }

    private boolean save() {
        try {
            String value = captureLayout().toString();
            getSharedPreferences("controls", MODE_PRIVATE).edit()
                .putString("layout", value).putString(profileKey(profile), value).apply();
            dirty = false;
            Toast.makeText(this, "Layout saved for the live game controls", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Exception error) {
            Toast.makeText(this, "Layout could not save", Toast.LENGTH_LONG).show();
            return false;
        }
    }
    @Override public void onBackPressed(){if(!dirty){super.onBackPressed();return;}new AlertDialog.Builder(this).setTitle("Save control changes?").setPositiveButton("Save",(d,w)->{if(save())finish();}).setNegativeButton("Discard",(d,w)->finish()).setNeutralButton("Continue editing",null).show();}
}
