package net.spudzware.launcher.quest;

/** No Android mocks or claimed static binary validation: exercises only consent/ownership state. */
public final class QuestExperimentalAccessHostTest {
    private static int checks;
    private static void check(boolean value) { checks++; if(!value)throw new AssertionError("check "+checks); }
    public static void main(String[] args) {
        QuestExperimentalAccess gate=new QuestExperimentalAccess();
        check(!gate.confirm("recipe-a",true,true));
        gate.reviewed("recipe-a");
        check(!gate.permits("recipe-a",true,true,true,false));
        check(!gate.confirm("recipe-a",false,true));
        check(!gate.confirm("recipe-a",true,false));
        check(!gate.confirm("recipe-b",true,true));
        check(gate.confirm("recipe-a",true,true));
        check(gate.permits("recipe-a",true,true,true,false));
        check(!gate.permits("recipe-a",false,true,true,false));
        check(!gate.permits("recipe-a",true,false,true,false));
        check(!gate.permits("recipe-a",true,true,false,false));
        check(!gate.permits("recipe-a",true,true,true,true));
        check(!gate.permits("recipe-b",true,true,true,false));
        gate.reviewed("recipe-b");
        check(!gate.permits("recipe-a",true,true,true,false));
        check(!gate.permits("recipe-b",true,true,true,false));
        check(gate.confirm("recipe-b",true,true));gate.clear();
        check(!gate.permits("recipe-b",true,true,true,false));
        gate.reviewed("");check(!gate.confirm("",true,true));
        gate.reviewed(null);check(!gate.confirm(null,true,true));
        QuestRuntimeOwnership owner=new QuestRuntimeOwnership();
        owner.rejected();check(!owner.blocksHome());owner.requested(7);
        check(owner.reconcile(false,false).equals("HANDOFF_PENDING_NO_EXIT_EVIDENCE"));
        check(owner.blocksHome());check(owner.reconcile(true,false).equals("MINECRAFT_PROCESS_ALIVE"));
        check(owner.blocksHome());check(owner.reconcile(true,false).equals("MINECRAFT_PROCESS_ALIVE"));
        check(owner.reconcile(false,true).equals("PROVEN_TERMINAL_OR_USER_EXIT"));
        check(!owner.blocksHome());
        System.out.println("PASS: "+checks+" consent/ownership assertions. No static binary, Android or headset test.");
    }
}
