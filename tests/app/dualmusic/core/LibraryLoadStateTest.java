package app.dualmusic.core;
public final class LibraryLoadStateTest {
    public static void main(String[] args){
        LibraryLoadState state=new LibraryLoadState();long old=state.begin("netease",true);
        check(state.isBusy("netease"),"first source is loading");
        long other=state.begin("kugou-concept",true);check(other>0,"other source proceeds independently");
        check(state.begin("netease",false)<0,"cannot request same page twice while busy");
        long fresh=state.begin("netease",true);check(!state.finish("netease",old),"old refresh response cannot commit");
        check(state.isBusy("netease"),"old response cannot unlock new refresh");
        check(state.finish("kugou-concept",other),"other platform completion is unaffected");
        check(state.finish("netease",fresh),"current refresh commits");
        long page=state.begin("netease",false);state.invalidate("netease");check(!state.finish("netease",page)&&!state.isBusy("netease"),"logout invalidates old page");
        System.out.println("LibraryLoadStateTest: 8 scenarios passed");
    }
    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}
}
