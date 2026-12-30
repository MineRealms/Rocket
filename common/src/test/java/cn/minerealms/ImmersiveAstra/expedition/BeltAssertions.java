package cn.minerealms.ImmersiveAstra.expedition;

import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import static cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout.*;
import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;
import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;

public final class BeltAssertions {
    public static void main(String[] args) {
        flightEnvelope();
        var shapes=new HashSet<Integer>();
        var materials=new HashSet<Integer>();
        var sites=new HashSet<Integer>();
        int total=0;
        for(long seed=0;seed<32;seed++) {
            var window=BeltField.nearby(seed,4096,4096,2048);
            for(var a:window) {
                if(Math.abs(a.x()-4096)>=2048 || Math.abs(a.z()-4096)>=2048) continue;
                total++;
                shapes.add(a.shape()); materials.add(a.type()); sites.add(a.site());
                check(a.r()>=9 && a.r()<=96 && a.y()-a.range()>0 && a.y()+a.range()<BeltField.HEIGHT-1,"extent");
                check(a.density(0,0,0)<0 && a.density(0,a.range(),0)>0,"surface");
                check(BeltField.nearby(seed,a.x(),a.z(),0).contains(a),"independent order");
                for(var b:window) if(!a.equals(b)) {
                    double clearance=Math.hypot(a.x()-b.x(),a.z()-b.z())-a.range()-b.range();
                    check(clearance>=BeltField.CLEARANCE,"overlap");
                    double distance=Math.hypot(Math.hypot(a.x()-b.x(),a.z()-b.z()),a.y()-b.y());
                    check(distance>=(a.r()>=LARGE&&b.r()>=LARGE?1800:320),"3D spacing");
                }
            }
            for(int x : List.of(-1,0,1)) {
                var a=BeltField.rock(seed,x,0);
                check(a!=null && a.site()!=0 && a.x()==x*256,"entry");
                check(BeltField.nearby(seed,a.x()-8,-8,8).contains(a) &&
                        BeltField.nearby(seed,a.x()+8,8,8).contains(a),"chunk seam");
            }
        }
        coverage();
        System.out.println("32 seeds, "+total+" bodies, "+shapes.size()+" shapes, "+materials.size()+" materials, sites "+sites);
        check(total>=400 && total<=880 && shapes.size()==4 && materials.size()==5 && sites.size()>=5,"diversity");
    }
    static void coverage() {
        int tested=0, fragments=0, workshops=0;
        for(long seed=0;seed<256;seed++) {
            for(var r : BeltField.nearby(seed, 4096, -4096, 2048)) {
                var chips = BeltField.arc(r);
                check(chips.equals(BeltField.arc(r)),"arc not repeatable");
                for(var chip:chips) {
                    fragments++;
                    int dx=Math.abs(chip.x()-r.x()), dz=chip.z()-r.z();
                    check(chip.y()>chip.radius() && chip.y()+chip.radius()<BeltField.HEIGHT-1,"debris out of world");
                    check(Math.max(dx,Math.abs(dz))+chip.radius()<=REACH,"arc not discoverable from chunk");
                    if (r.site()!=NONE) check(dz<=0 || dx>=35+chip.radius(),"pier obstructed");
                    if (r.site()==VAULT) check(Math.abs(dz)>=6+chip.radius(),"vault obstructed");
                }
                if (dock(r.site())) for(int sign:new int[]{1,-1}) {
                    int x=r.x()+palletX(r,sign), z=r.z()+palletZ(r);
                    check((x-2>>4)==(x+2>>4) && (z-2>>4)==(z+2>>4),"pallet split across chunks");
                    check(Math.abs(x-r.x())>=15 && z-r.z()>=r.range()+11,"pallet obstructs approach");
                    check(BeltField.nearby(seed,(x&~15)+8,(z&~15)+8,8).contains(r),"pallet outside generator search");
                    if (workshop(r, sign)) {
                        check((x-3>>4)==(x+3>>4) && (z-3>>4)==(z+3>>4),"workshop split across chunks");
                        check(z-3>r.z()+r.range()+8,"workshop attached to pier");
                        workshops++;
                    }
                    tested++;
                }
            }
        }
        for(int site=RELAY;site<=LAB;site++) {
            int s=START;
            check(advance(site,0,0)==0 && !available(site,s,UPPER),"started early");
            if (site==MINE) check(advance(site,s,1)==s,"winch before hook");
            for(int i=0;i<tasks(site).size();i++) {
                int step=site==MINE?i:tasks(site).size()-i-1;
                s=advance(site,s,step);
                check(advance(site,s,step)==s,"duplicate step");
            }
            check(available(site,s,UPPER) && !available(site,s|UPPER,UPPER),"cache replay");
            check(available(site,s|UPPER,LOWER)==deep(site),"lower deck access");
            check(((s&AIR)!=0)==(site==RELAY),"vacuum seal");
            for(int radius:new int[]{40,96}) walk(new Rock(0,124,0,radius,CARBON,0,site,23,1,0,1,1));
        }
        check(tested>50 && fragments>5000,"insufficient belt sample");
        check(workshops>0,"no salvage workshops");
        System.out.println("Salvage workshops: "+workshops);
        System.out.println("Ruin reachability: 10 plans; checked "+tested+" pallet placements and "+fragments+" debris centers");
    }

    /** Verify all interaction points are reachable from the actual radar mouth in a fully solid host. */
    static void walk(Rock r) {
        int e=r.range(), width=2*e+5, plane=width*width, center=plane*11+width*(e+2)+e+2;
        String[] cells=new String[plane*23];
        for(int x=-e;x<=e;x++) for(int z=-21;z<=e;z++){
            int base=center+x+z*width;
            RuinLayout.write(r,x,z,(y,id)->cells[base+y*plane]=id==null?"air":id);
        }
        boolean[] seen=new boolean[cells.length];
        int[] offsets={-1,1,-width,width,-plane,plane};
        var queue=new ArrayDeque<Integer>();
        int start=center+e*width;
        check(clear(cells[start])&&clear(cells[start+plane]),"blocked radar mouth");
        seen[start]=true;
        queue.add(start);
        while(!queue.isEmpty()){
            int i=queue.remove();
            for(int step:offsets){
                int j=i+step;
                if (!seen[j] && clear(cells[j]) && clear(cells[j+plane])) {
                    seen[j]=true;
                    queue.add(j);
                }
            }
        }
        check(seen[center]&&FLOOR.equals(cells[center-plane]),"unsafe landing");
        check(PANEL.equals(cells[center+5*width])&&seen[center+4*width],"terminal inaccessible");
        check(CACHE.equals(cells[center-5*width])&&seen[center-4*width],"cache inaccessible");
        if (deep(r.site())) check(CACHE.equals(cells[center-5-4*width-8*plane])&&seen[center-4-4*width-8*plane],"lower cache inaccessible");
        if (r.site()==RELAY) check(seen[center-12*width],"shelter inaccessible");
        if (r.site()==VAULT) check(seen[center-e]&&seen[center+e],"second entrance inaccessible");
        for(var task:tasks(r.site())) {
            int at=center+task.x()+task.y()*plane+task.z()*width;
            check(task.block().equals(cells[at]) && seen[at+1],"missing or blocked "+task.key());
        }
    }

    static void flightEnvelope() {
        for(double dist=0;dist<100;dist+=.125){
            double normal=BeltKinematics.towSpeed(false,dist),heavy=BeltKinematics.towSpeed(true,dist);
            check(normal<.52&&normal>=heavy&&heavy<.30&&heavy>=0,"tow outruns cargo");
            if(dist>=28)check(normal==0,"snagged tow keeps moving");
            double cap=BeltKinematics.approachSpeed(2.2,dist);
            if(dist<=5)check(cap<=.15,"airlock overspeed");
            if(dist>=32)check(cap==2.2,"deep-space throttle restricted");
        }
        int[] ticks={0,3000,2100,1500,1000,320};
        for (int grade=1;grade<=5;grade++) {
            int duration=BeltKinematics.duration(grade);
            check(duration==ticks[grade],"wrong expedition duration");
            check(BeltKinematics.rise(0,duration)==0,"detached from berth");
            check(BeltKinematics.rise(duration/2,duration)==1,"unsafe handoff height");
            double last=0;
            for (int t=1;t<=duration/2;t++) {
                double rise=BeltKinematics.rise(t,duration);
                check(rise>=last-1e-12&&rise<=1.000001,"flight reverses");
                last=rise;
            }
            int highest=0;
            for (int t=0;t<TransitPlan.CYCLE;t++) {
                int actual=TransitPlan.charge(grade,"asteroid_belt","earth",t,false);
                check(actual>0&&actual<=BeltKinematics.reserve(grade),"underfunded return");
                highest=Math.max(highest,actual);
            }
            check(highest==BeltKinematics.reserve(grade),"overcharged escrow");
            for (double brake:new double[]{.044,.06,.16}) {
                for (double v=0;v<=BeltKinematics.speed(grade);v+=.01) {
                    double d=BeltKinematics.brakingDistance(v,brake);
                    check(Math.abs(v-BeltKinematics.limit(d,brake))<1e-9,"braking inverse");
                    double traveled=0;
                    for(double u=v;u>0;u-=brake)traveled+=u;
                    check(traveled+v<=d,"insufficient latency margin");
                }
            }
        }
        System.out.println("Belt: 5 engine grades, 1560000 return quotes and braking envelopes passed");
    }

    static boolean clear(String id) { return "air".equals(id) || CURTAIN.equals(id); }
    static void check(boolean b,String reason) { if(!b) throw new AssertionError(reason); }
}
