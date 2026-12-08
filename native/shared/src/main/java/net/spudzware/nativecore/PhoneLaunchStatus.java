package net.spudzware.nativecore;

/** Phone-only progress for the account gate before the game starts. */
public final class PhoneLaunchStatus {
    private PhoneLaunchStatus() {}
    public static boolean terminal(MicrosoftAuth.Snapshot state){
        return state.status.equals("error")||state.status.equals("reauthentication")||state.status.equals("disconnected")||state.status.equals("cancelled")||state.status.equals("connected")&&!state.ready();
    }
    public static String text(MicrosoftAuth.Snapshot state){
        if(state.ready())return "Microsoft session verified. Waiting for the game display…";
        return AccountPresentation.title(state)+"\n"+MicrosoftAuth.stageName(state.stage)+"\n"+AccountPresentation.detail(state);
    }
}
