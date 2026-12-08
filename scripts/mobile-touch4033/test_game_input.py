"""Actual JVM input helper with named26.3 API fixtures and real JOML; never starts Minecraft."""
from pathlib import Path
import subprocess, urllib.request, hashlib, json
R=Path(__file__).resolve().parents[2];B=R/'Build/mobile-touch4033/jvm';S=B/'src';C=B/'classes';D=R/'Reports/mobile-touch4033'
S.mkdir(parents=True,exist_ok=True);C.mkdir(exist_ok=True)
lib=B/'joml-1.10.9.jar';url='https://repo.maven.apache.org/maven2/org/joml/joml/1.10.9/joml-1.10.9.jar'
if not lib.exists():
    data=urllib.request.urlopen(url,timeout=40).read();pin=urllib.request.urlopen(url+'.sha1',timeout=40).read().decode().strip()
    assert hashlib.sha1(data).hexdigest()==pin;lib.write_bytes(data)
files={
'net/minecraft/world/phys/Vec3.java':'public class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}',
'net/minecraft/world/phys/AABB.java':'public class AABB {public AABB(double a,double b,double c,double d,double e,double f){}}',
'net/minecraft/core/BlockPos.java':'public class BlockPos {}',
'net/minecraft/core/Direction.java':'public enum Direction {UP}',
'net/minecraft/world/phys/HitResult.java':'public class HitResult {public enum Type{MISS,BLOCK,ENTITY}public Type getType(){return Type.MISS;}public Vec3 getLocation(){return new Vec3(0,0,-2);}}',
'net/minecraft/world/phys/BlockHitResult.java':'import net.minecraft.core.*;public class BlockHitResult extends HitResult {public boolean hit=true;private final BlockPos pos=new BlockPos();public Type getType(){return hit?Type.BLOCK:Type.MISS;}public BlockPos getBlockPos(){return pos;}public Direction getDirection(){return Direction.UP;}}',
'net/minecraft/world/phys/EntityHitResult.java':'import net.minecraft.world.entity.Entity;public class EntityHitResult extends HitResult {public Type getType(){return Type.ENTITY;}public Entity getEntity(){return new Entity();}}',
'net/minecraft/world/entity/Entity.java':'public class Entity {public boolean isSpectator(){return false;}public boolean isPickable(){return true;}}',
'net/minecraft/world/item/Item.java':'public class Item {}',
'net/minecraft/world/item/BlockItem.java':'public class BlockItem extends Item {}',
'net/minecraft/world/item/ItemStack.java':'public class ItemStack {public Item item=new BlockItem();public Item getItem(){return item;}}',
'net/minecraft/world/InteractionHand.java':'public enum InteractionHand {MAIN_HAND}',
'net/minecraft/client/player/LocalPlayer.java':'import net.minecraft.world.entity.*;import net.minecraft.world.item.*;import net.minecraft.world.*;public class LocalPlayer extends Entity {public ItemStack stack=new ItemStack();public int swings;public ItemStack getMainHandItem(){return stack;}public double blockInteractionRange(){return 4.5;}public double entityInteractionRange(){return 3;}public void swing(InteractionHand hand){swings++;}}',
'net/minecraft/world/level/ClipContext.java':'import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;public class ClipContext {public enum Block {OUTLINE {public String toString(){return "outline";}}}public enum Fluid{NONE}public final Vec3 start,end;public ClipContext(Vec3 a,Vec3 b,Block c,Fluid d,Entity e){start=a;end=b;}}',
'net/minecraft/world/level/BlockGetter.java':'import net.minecraft.world.phys.*;public interface BlockGetter {default BlockHitResult clip(ClipContext c){Level level=(Level)this;level.last=c;return level.result;}}',
'net/minecraft/world/level/Level.java':'import net.minecraft.world.phys.*;public class Level implements BlockGetter {public BlockHitResult result=new BlockHitResult();public ClipContext last;}',
'net/minecraft/world/entity/projectile/ProjectileUtil.java':'import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;import java.util.function.*;public class ProjectileUtil {public static EntityHitResult result;public static double distance;public static EntityHitResult getEntityHitResult(Entity e,Vec3 a,Vec3 b,AABB box,Predicate<Entity> p,double d){distance=d;return result;}}',
'net/minecraft/client/multiplayer/MultiPlayerGameMode.java':'import net.minecraft.core.*;import net.minecraft.client.player.*;import net.minecraft.world.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;public class MultiPlayerGameMode {public int starts,continues,stops,attacks,places;public boolean startDestroyBlock(BlockPos p,Direction d){starts++;return true;}public boolean continueDestroyBlock(BlockPos p,Direction d){continues++;return true;}public void stopDestroyBlock(){stops++;}public void attack(Entity p,Entity e){attacks++;}public void useItemOn(LocalPlayer p,InteractionHand h,BlockHitResult hit){places++;}}',
'net/minecraft/client/Camera.java':'import org.joml.*;import net.minecraft.world.phys.*;public class Camera {public Matrix4f getViewRotationProjectionMatrix(Matrix4f m){return m.perspective((float)java.lang.Math.PI/2,2,.05f,100f);}public Vec3 position(){return new Vec3(0,0,0);}}',
'net/minecraft/client/renderer/GameRenderer.java':'public class GameRenderer {public net.minecraft.client.Camera mainCamera(){return new net.minecraft.client.Camera();}}',
'net/minecraft/client/Minecraft.java':'''import net.minecraft.client.player.*;import net.minecraft.client.multiplayer.*;import net.minecraft.world.level.*;import net.minecraft.world.phys.*;import net.minecraft.client.renderer.*;
public class Minecraft {private static final Minecraft instance=new Minecraft();public static Minecraft getInstance(){return instance;}public LocalPlayer player=new LocalPlayer();public Level level=new Level();public HitResult hitResult=new BlockHitResult();public MultiPlayerGameMode gameMode=new MultiPlayerGameMode();public GameRenderer gameRenderer=new GameRenderer();public Object options=new Object();public Gui gui=new Gui();public boolean paused,same=true;public static class Gui {public Hud hud=new Hud();}public static class Hud {public boolean isHidden(){return false;}}public static class Window {public int getGuiScaledWidth(){return 500;}public int getGuiScaledHeight(){return 300;}}public Window getWindow(){return new Window();}public boolean isSameThread(){return same;}public boolean isPaused(){return paused;}}''',
'org/lwjgl/glfw/CallbackBridge.java':'''import java.nio.charset.StandardCharsets;public class CallbackBridge {public static volatile String packet,command="";public static volatile Thread transportThread;public static volatile long delay;public static volatile int calls;public static volatile boolean fail;public static final ThreadLocal<Boolean> attached=ThreadLocal.withInitial(()->true);public static String nativeClipboard(int action,byte[] b){transportThread=Thread.currentThread();calls++;attached.set(false);try{Thread.sleep(delay);}catch(InterruptedException x){Thread.currentThread().interrupt();}if(fail){fail=false;throw new IllegalStateException("simulated bridge failure");}if(action!=2010||b[b.length-1]!=0)throw new AssertionError("input packet must be NUL terminated");packet=new String(b,0,b.length-1,StandardCharsets.US_ASCII);String c=command;command="";return c;}}''',
'net/spudzware/input/TouchJvmHarness.java':'''import net.minecraft.client.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.projectile.*;import org.lwjgl.glfw.CallbackBridge;
public class TouchJvmHarness {static int checks;static void ok(boolean b,String m){if(!b)throw new AssertionError(m);checks++;}
public static void main(String[] args)throws Exception {Minecraft c=Minecraft.getInstance();ok(PhoneTouchActions.supported(c),"named26.3 API");
PhoneTouchActions.tick(c,"tap,0.5,0.5");ok(c.gameMode.places==1&&c.gameMode.attacks==0,"block tap only places");ok(Math.abs(c.level.last.end.z+4.5)<.001,"real block reach");
PhoneTouchActions.tick(c,"tap,0.25,0.5");ok(c.level.last.end.x< -2&&Math.abs(c.level.last.end.y)<.001,"left pixel ray differs from crosshair");
ProjectileUtil.result=new EntityHitResult();PhoneTouchActions.tick(c,"tap,0.5,0.5");ok(c.gameMode.attacks==1&&c.gameMode.places==2,"entity tap only attacks");ok(ProjectileUtil.distance==4,"block occludes entity picking");ProjectileUtil.result=null;
PhoneTouchActions.tick(c,"hold,0.5,0.5");PhoneTouchActions.tick(c,"hold,0.5,0.5");ok(c.gameMode.starts==1&&c.gameMode.continues==1&&c.gameMode.places==2,"hold mines without placing");PhoneTouchActions.tick(c,"stop");ok(c.gameMode.stops==1,"release stops mining");
c.paused=true;PhoneTouchActions.tick(c,"tap,0.5,0.5");ok(c.gameMode.places==2,"paused refuses interaction");c.paused=false;c.same=false;PhoneTouchActions.tick(c,"tap,0.5,0.5");ok(c.gameMode.places==2,"wrong thread refused");c.same=true;
PhoneTouchActions.tick(c,"tap,NaN,0.5");PhoneTouchActions.tick(c,"tap,1.5,0.5");ok(c.gameMode.places==2,"invalid touches refused");
c.level.result.hit=false;PhoneTouchActions.tick(c,"tap,0.5,0.5");ok(c.gameMode.places==2,"missing block not placed");c.level.result.hit=true;
PhoneTouchActions.tick(c,"hold,0.5,0.5");Thread.sleep(270);PhoneTouchActions.tick(c,"");ok(c.gameMode.stops==2,"lost touch dead-man stops mining");
CallbackBridge.command="tap,0.5,0.5";PhoneTouchContext.poll();for(int i=0;i<30&&c.gameMode.places<3;i++){Thread.sleep(55);PhoneTouchContext.poll();}ok(CallbackBridge.packet.equals("1,1,1,1,500,300,0,1"),"context packet and new Hud API");ok(c.gameMode.places==3,"returned command handled");
ok(CallbackBridge.transportThread!=Thread.currentThread(),"JNI transport does not run on SDL/game thread");
ok(Boolean.TRUE.equals(CallbackBridge.attached.get()),"SDL render-thread attachment survives bridge detachment");
ok(CallbackBridge.transportThread.isDaemon(),"transport cannot keep JVM alive");
// Settle the previous request then stall Android: polling must stay nonblocking,
// retain a single in-flight request, and discard its stale interaction response.
Thread.sleep(60);CallbackBridge.delay=400;CallbackBridge.command="tap,0.5,0.5";PhoneTouchContext.poll();Thread.sleep(60);int before=c.gameMode.places;int calls=CallbackBridge.calls;
long t=System.nanoTime();PhoneTouchContext.poll();ok(System.nanoTime()-t<20_000_000L,"slow transport never waits on input poll");
Thread.sleep(60);PhoneTouchContext.poll();ok(CallbackBridge.calls==calls,"no unbounded queue while Android is slow");
Thread.sleep(400);CallbackBridge.delay=0;PhoneTouchContext.poll();ok(c.gameMode.places==before,"stale delayed tap is discarded");
Thread.sleep(60);CallbackBridge.fail=true;PhoneTouchContext.poll();Thread.sleep(60);PhoneTouchContext.poll();Thread.sleep(1050);CallbackBridge.command="tap,0.5,0.5";PhoneTouchContext.poll();for(int i=0;i<30&&c.gameMode.places==before;i++){Thread.sleep(55);PhoneTouchContext.poll();}ok(c.gameMode.places==before+1,"bridge failure recovers without reusing failed future");
System.out.println("PASS "+checks+" JVM input checks; fixtures are not real gameplay");}}'''
}
for name,source in files.items():
    p=S/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+str(Path(name).parent).replace('\\','.').replace('/','.')+';'+source,encoding='utf-8')
java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');sources=[str(p) for p in S.rglob('*.java')]+[str(R/'scripts/mobile-touch4031/PhoneTouchContext.java'),str(R/'scripts/mobile-touch4031/PhoneTouchActions.java')]
x=subprocess.run([str(java/'javac.exe'),'-encoding','UTF-8','-cp',str(lib),'-d',str(C)]+sources,capture_output=True,text=True,encoding='utf-8');assert x.returncode==0,x.stderr
x=subprocess.run([str(java/'java.exe'),'-cp',str(C)+';'+str(lib),'net.spudzware.input.TouchJvmHarness'],capture_output=True,text=True,encoding='utf-8');(D/'JVM_INPUT_TEST.txt').write_text(x.stdout+x.stderr,encoding='utf-8');print(x.stdout+x.stderr);assert x.returncode==0
(D/'JVM_INPUT_DEPENDENCY.json').write_text(json.dumps({'url':url,'sha256':hashlib.sha256(lib.read_bytes()).hexdigest(),'scope':'test fixture only, not added to APK'},indent=2),encoding='utf-8')

