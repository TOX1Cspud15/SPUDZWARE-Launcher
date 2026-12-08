package net.spudzware.launcher.quest;

/** Session-only review for ordinary Play on an unverified recipe; never physical acceptance. */
final class QuestPlayConsent {
    private String instance="",recipe="";private boolean confirmed;
    void clear(){instance=recipe="";confirmed=false;}
    void reviewed(String selected,String identity){clear();if(selected!=null&&identity!=null&&!selected.isEmpty()&&!identity.isEmpty()){instance=selected;recipe=identity;}}
    boolean confirm(String selected,String identity,boolean complete,boolean revoked){confirmed=complete&&!revoked&&!instance.isEmpty()&&instance.equals(selected)&&recipe.equals(identity);return confirmed;}
    boolean permits(String selected,String identity,boolean complete,boolean revoked){return confirmed&&complete&&!revoked&&instance.equals(selected)&&recipe.equals(identity);}
}
