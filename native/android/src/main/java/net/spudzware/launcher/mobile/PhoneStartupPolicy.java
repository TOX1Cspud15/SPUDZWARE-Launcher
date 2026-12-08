package net.spudzware.launcher.mobile;

/** Only the first saved-session restore owns the opening screen. */
final class PhoneStartupPolicy {
    private boolean waiting=true;
    boolean waiting(){return waiting;}
    boolean accountState(String status){
        if(!waiting)return false;
        if("restoring".equals(status)||"authorizing".equals(status)||"requesting".equals(status))return false;
        waiting=false;return true;
    }
    void openAccount(){waiting=false;}
}
