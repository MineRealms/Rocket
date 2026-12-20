package cn.minerealms.ImmersiveAstra.elevator;

/** North edge: UV starter, controller, maintenance. Port coordinates rotate around the chunk corner. */
public final class WarpLayout {
    public static final int SIDE=32, HEIGHT=20;
    public static final long BOOT=64_000_000L, PACKET=524_288L, CARTRIDGE=48_000L*PACKET;
    private WarpLayout() {}

    public static char cell(int x,int y,int z) {
        int a=Math.min(x,31-x), b=Math.min(z,31-z);
        if(y==0 && z==0) {
            if(x==14)return 'E';
            if(x==15)return 'S';
            if(x==16)return 'M';
        }
        boolean tower=a>=6 && a<=9 && b>=6 && b<=9;
        boolean hub=a>=14 && b>=14;
        boolean shaft=tower && a>=7 && a<=8 && b>=7 && b<=8;
        if(y==0){
            if(a==7 && b==7)return 'D';
            if(a==8 && b==8)return 'I';
            if(Math.min(a,b)<2)return 'H';
            return tower || hub || a==15 || b==15 ? 'T' : ' ';
        }
        if(y==1){
            if(shaft)return a==b?'T':'C';
            if(hub && a==15 && b==15)return 'N';
            if(tower||hub)return 'W';
        }
        return shaft && (y==2||y==3)?'P':' ';
    }
    public static String[] slice(int z) {
        var rows=new String[4];
        for(int y=0;y<4;y++){
            var row=new StringBuilder();
            for(int x=0;x<SIDE;x++)row.append(cell(x,y,z));
            rows[y]=row.toString();
        }
        return rows;
    }
}
