package net.spudzware.nativecore;
import java.util.ArrayDeque;
/** Launcher Back never exits the headset app; Home is the root. */
public final class QuestNavigation {
    private final ArrayDeque<String> history=new ArrayDeque<>();private String page="Home";
    public String go(String target){if(target.equals("Home"))history.clear();else if(!target.equals(page)){if(history.size()>=24)history.removeFirst();history.addLast(page);}page=target;return page;}
    public String back(){page=history.isEmpty()?"Home":history.removeLast();return page;}
    public String page(){return page;}
}
