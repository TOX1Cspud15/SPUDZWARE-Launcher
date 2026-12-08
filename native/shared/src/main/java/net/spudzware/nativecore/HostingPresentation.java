package net.spudzware.nativecore;
import java.util.Arrays;
/** One primary state, derived from the separate Minecraft/relay facts. */
public final class HostingPresentation {
 public static String state(String server,String relay,boolean processRunning){boolean ready=server.equals("online")&&processRunning;if(ready&&relay.equals("connected"))return "ONLINE";if(ready)return Arrays.asList("error","unauthorized","disconnected","reconnecting").contains(relay)?"CONNECTION ERROR":"CONNECTING YOUR SPUDZWARE ADDRESS";switch(server){case "installing":return "SETTING UP";case "starting":return "STARTING";case "stopping":return "STOPPING";case "error":case "orphaned":case "needs recovery":return "REPAIR REQUIRED";default:return "OFFLINE";}}
}
