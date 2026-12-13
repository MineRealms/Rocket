package cn.minerealms.ImmersiveAstra.expedition;

import java.util.HashSet;
import java.util.List;

public final class BeltAssertions {
    public static void main(String[] args) {
        var shapes=new HashSet<Integer>();
        var materials=new HashSet<Integer>();
        var sites=new HashSet<Integer>();
        int total=0;
        for(long seed=0;seed<32;seed++) {
            var window=BeltField.nearby(seed,4096,4096,1024);
            for(var a:window) {
                if(Math.abs(a.x()-4096)>=1024 || Math.abs(a.z()-4096)>=1024) continue;
                total++;
                shapes.add(a.shape()); materials.add(a.type()); sites.add(a.site());
                check(a.r()>=9 && a.r()<=96 && a.y()-a.range()>0 && a.y()+a.range()<255,"extent");
                check(a.density(0,0,0)<0 && a.density(0,a.range(),0)>0,"surface");
                check(BeltField.nearby(seed,a.x(),a.z(),0).contains(a),"independent order");
                for(var b:window) if(!a.equals(b)) {
                    double clearance=Math.hypot(a.x()-b.x(),a.z()-b.z())-a.range()-b.range();
                    check(clearance>=BeltField.CLEARANCE,"overlap");
                }
            }
            for(int x : List.of(-1,0,1)) {
                var a=BeltField.rock(seed,x,0);
                check(a!=null && a.site()!=0 && a.x()==x*256,"entry");
                check(BeltField.nearby(seed,a.x()-8,-8,8).contains(a) &&
                        BeltField.nearby(seed,a.x()+8,8,8).contains(a),"chunk seam");
            }
        }
        System.out.println("32 seeds, "+total+" bodies, "+shapes.size()+" shapes, "+materials.size()+" materials, sites "+sites);
        check(total>=288 && total<=620 && shapes.size()==4 && materials.size()==5 && sites.size()>=5,"diversity");
    }
    static void check(boolean b,String reason) { if(!b) throw new AssertionError(reason); }
}
