package net.spudzware.nativecore;

/** Safe public account state shared by the native phone and spatial menu. No tokens or provider prose. */
public final class AccountPresentation {
    private AccountPresentation() {}
    public static boolean expired(MicrosoftAuth.Snapshot state) {return state.problem.equals("expired") || state.status.equals("connected") && state.sessionExpiresAt <= System.currentTimeMillis();}
    public static String title(MicrosoftAuth.Snapshot state) {
        if (state.ready()) return "Minecraft Java verified";
        if (state.microsoftConnected&&state.status.equals("connected")&&!state.javaOwned)return "Microsoft connected";
        if (state.problem.equals("storage")) return "Secure account storage unavailable";
        if (state.problem.equals("not_owned")) return "Minecraft Java not owned";
        if (state.problem.equals("approval")) return "Minecraft Services access unavailable";
        if (expired(state)) return "Authentication expired";
        if (state.problem.equals("network")) return "Connection interrupted";
        if (state.status.equals("error")) return "Minecraft Services could not connect";
        if (state.status.equals("authorizing")) return "Checking Minecraft account";
        if (state.status.equals("waiting")) return "Continue on Microsoft’s website";
        if (state.status.equals("requesting") || state.status.equals("restoring")) return "Connecting your account";
        return "Connect Minecraft";
    }
    public static String detail(MicrosoftAuth.Snapshot state) {
        if (state.problem.equals("storage")) return "Your account could not be saved securely. Try again; your worlds and profiles are safe.";
        if (expired(state)) return "Sign in again for a fresh, secure session.";
        switch (state.problem) {
            case "approval": return "Microsoft connected. Minecraft Services rejected SPUDZWARE Launcher. Application approval may still be pending. Please try again later.";
            case "not_owned": return "Minecraft: Java Edition ownership is required to play. You can stay signed in, browse content and manage your instances.";
            case "expired": return "Sign in again for a fresh, secure session.";
            case "network": return "Check your internet connection and try again. Your worlds and profiles are safe.";
            case "services": return "Minecraft Services could not complete verification. Try again in a moment.";
            default: return state.ready() ? "Microsoft connected · Minecraft Services connected · Java owned" : state.status.equals("waiting")?"Finish signing in on Microsoft's website, then return here.":state.status.equals("error")||state.status.equals("reauthentication")?"Sign in again to verify your Minecraft account.":"Connecting your Minecraft account…";
        }
    }
    public static String technicalDetail(MicrosoftAuth.Snapshot state){return net.spudzware.nativecore.runtime.RuntimeLog.safe(MicrosoftAuth.stageName(state.stage)+" · "+state.status+"\n"+state.message);}
    public static String uuid(String value) {
        if (value == null) return "";
        if (value.matches("[a-fA-F0-9]{32}")) return value.substring(0,8)+"-"+value.substring(8,12)+"-"+value.substring(12,16)+"-"+value.substring(16,20)+"-"+value.substring(20);
        return value;
    }
}
