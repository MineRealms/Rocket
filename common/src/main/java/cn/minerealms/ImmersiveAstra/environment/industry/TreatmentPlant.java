package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Shared blueprint. Front is z=0, layer 0 is the foundation. The controller is at y=1. */
public enum TreatmentPlant {
    SCRUBBER("exhaust_scrubbing_tower", "Exhaust Scrubbing Tower", GTValues.EV, 5,7,5,"inert_ptfe"),
    PRESS("water_reclamation_works", "Water Reclamation Works", GTValues.IV, 7,4,5,"stable_titanium"),
    GROUT("deep_backfill_station", "Deep Backfill Station", GTValues.LuV, 5,5,5,"robust_tungstensteel"),
    CLIMATE("atmospheric_regulator", "Planetary Atmospheric Regulator", GTValues.ZPM, 9,7,9,"sturdy_hsse"),
    OASIS("oasis_life_support", "Oasis Life Support Plant", GTValues.LuV, 5,5,7,"sturdy_hsse"),
    DISTRICT("district_life_support", "District Life Support Plant", GTValues.ZPM, 7,6,9,"sturdy_hsse"),
    GRAVITY("orbital_gravity_works", "Orbital Gravity Plant", GTValues.LuV, 5,5,5,"sturdy_hsse"),
    COOLING("orbital_thermal_works", "Orbital Thermal Plant", GTValues.LuV, 5,5,7,"sturdy_hsse"),
    FREIGHT("freight_packing_line", "Bulk Freight Packing Line", GTValues.IV, 5,4,7,"robust_tungstensteel"),
    CULTURE("sterile_culture_line", "Sterile Culture Line", GTValues.IV, 5,5,7,"robust_tungstensteel"),
    GENERATOR("biofat_turbine", "Biofat Turbine", GTValues.EV, 5,4,5,"stable_titanium"),
    ASTRAL("spectrum_interferometer", "Orbital Spectrum Interferometer", GTValues.IV, 5,6,5,"robust_tungstensteel"),
    RIFT("rift_stabilizer", "Orbital Rift Stabilizer", GTValues.LuV, 7,6,7,"sturdy_hsse"),
    DEFENSE("defense_power_plant", "Point Defense Power Plant", GTValues.IV, 5,4,5,"robust_tungstensteel"),
    ENGINE1("vessel_main_drive_mk1", "Vessel Main Drive Mk I", GTValues.IV, 5,5,5,"robust_tungstensteel"),
    ENGINE2("vessel_main_drive_mk2", "Vessel Main Drive Mk II", GTValues.LuV, 5,5,5,"sturdy_hsse"),
    ENGINE3("vessel_main_drive_mk3", "Vessel Main Drive Mk III", GTValues.ZPM, 5,5,7,"sturdy_hsse"),
    ENGINE4("vessel_main_drive_mk4", "Vessel Main Drive Mk IV", GTValues.UV, 5,5,7,"sturdy_hsse"),
    ENGINE5("vessel_main_drive_mk5", "Vessel Main Drive Mk V", GTValues.UHV, 5,5,9,"sturdy_hsse");

    public final String id, title, texture;
    public final int tier, width, height, depth;

    TreatmentPlant(String id,String title,int tier,int w,int h,int d,String texture) {
        this.id=id;
        this.title=title;
        this.tier=tier;
        width=w;
        height=h;
        depth=d;
        this.texture=texture;
    }

    public BlockPos cell(BlockPos front, Direction facing, int x, int y, int z) {
        return front.relative(facing.getClockWise(),x-width/2).relative(facing.getOpposite(),z).above(y-1);
    }

    public boolean outputs() { return this==SCRUBBER || this==PRESS; }

    public boolean industrial() { return ordinal() >= OASIS.ordinal(); }
    public boolean engine() {
        return switch(this) {
            case ENGINE1, ENGINE2, ENGINE3, ENGINE4, ENGINE5 -> true;
            default -> false;
        };
    }

    public int tierIndex() { return engine() ? tier-GTValues.IV+1 : 0; }

    public TreatmentPlant previousDrive() {
        return switch (this) {
            case ENGINE2 -> ENGINE1;
            case ENGINE3 -> ENGINE2;
            case ENGINE4 -> ENGINE3;
            case ENGINE5 -> ENGINE4;
            default -> throw new IllegalStateException("No predecessor for "+id);
        };
    }
    public boolean itemOut() { return outputs() || this==OASIS || this==DISTRICT || this==FREIGHT || this==CULTURE || this==ASTRAL || this==RIFT; }
    public boolean fluidOut() { return outputs() || this==GENERATOR || this==COOLING || this==FREIGHT || engine(); }
    public int fluids() { return this==CLIMATE || this==OASIS || this==DISTRICT || engine()?2:1; }
    public String receiver() {
        return switch(this) {
            case OASIS -> "habitat_oasis";
            case DISTRICT -> "habitat_district";
            case GRAVITY -> "gravity_generator_luv";
            case COOLING -> "space_heater_luv";
            default -> "";
        };
    }

    public char symbol(int x,int y,int z) {
        int a=Math.abs(x-width/2), b=Math.abs(z-depth/2);
        boolean side=a==width/2, end=b==depth/2;
        if(y==1 && z==0 && a==0)return 'S';
        if(y==0) {
            if(side!=end)return 'H';
            if(this==GROUT && a==0 && b==0)return 'T';
            return 'C';
        }
        return switch(this) {
            case SCRUBBER -> {
                if(y==6)yield a+b==0?'F':'C';
                if(y==2 || y==4)yield end?'C':side?'G':a==0?'P':'.';
                yield side||end?'C':y==1?'.':'F';
            }
            case PRESS -> {
                if(y==3)yield a<=1 && b==0?'G':'C';
                if(side||end)yield y==2 && end && a<=1?'G':'C';
                if(a==2)yield y==1?'B':'P';
                yield b==0?'F':'.';
            }
            case GROUT -> {
                if(y==4)yield a+b==0?'B':'C';
                if(side||end)yield y==2 && !end && b==0?'G':'C';
                if(a+b==0)yield 'T';
                yield a==b && y==2?'B':'.';
            }
            case CLIMATE -> {
                // Recess the corners around a raised ring of four exchanger columns.
                if(y==6)yield a==3 && b<=3 || b==3 && a<=3?'C':a==0 && b==0?'F':' ';
                if(side||end)yield y==1?'C':a+b==4?'G':a+b==7?'C':' ';
                if(a==3 && b==3)yield y==3?'B':'T';
                if(a==3||b==3)yield y==5?'C':y==3?'G':' ';
                yield a+b==0?'P':y==2 && a+b<=2?'F':'.';
            }
            default -> {
                if(y==2 && z==0 && a==0 && !receiver().isEmpty())yield 'U';
                if(engine()){
                    // Open exhaust on the controller side, straight thrust tube behind it.
                    if(a==0 && y==2)yield z==0?'.':'T';
                    if(a+Math.abs(y-2)==1)yield z%2==0?'L':'B';
                    if(y==height-1 || side || end)yield side && y==2 && !end?'G':'C';
                    yield '.';
                }
                if(y==height-1)yield a==0 && b==0?(this==ASTRAL?'G':'L'):'C';
                if(side||end)yield y==2 && !end && (side||a==0)?'G':'C';
                if(this==FREIGHT || this==GENERATOR)yield a==0?y==1?'B':'T':b==0?'L':'.';
                if(this==RIFT || this==GRAVITY)yield a+b==1?y==2?'L':'B':'.';
                if(this==ASTRAL)yield a+b==0?'G':a==b?y==3?'L':'P':'.';
                if(a==1 && b==1)yield y==1?'L':tier>=GTValues.LuV?'T':'P';
                yield y==2 && a==0?'F':'.';
            }
        };
    }
}
