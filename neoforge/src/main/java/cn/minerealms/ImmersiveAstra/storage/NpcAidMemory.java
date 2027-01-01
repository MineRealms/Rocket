package cn.minerealms.ImmersiveAstra.storage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffects;
import cn.minerealms.ImmersiveAstra.frontier.exchange.NpcSight;

/** Medical notes for the main mod's local social journal. A note is never a claim or a grant. */
public final class NpcAidMemory {
    private NpcAidMemory() {}

    static boolean canSee(Mob observer, LivingEntity subject) {
        return !subject.isInvisible() && !observer.hasEffect(MobEffects.BLINDNESS)
                && observer.hasLineOfSight(subject);
    }

    static boolean canNotice(Mob observer, LivingEntity subject) {
        return NpcSight.isFacing(observer, subject.getEyePosition()) && canSee(observer, subject);
    }

    private static CompoundTag journal(Mob medic, boolean write) {
        var root = medic.getPersistentData();
        if (write && !root.contains("AstraResidentSocial")) root.put("AstraResidentSocial", new CompoundTag());
        return root.getCompound("AstraResidentSocial");
    }

    public static void consider(Mob medic, String action, String reason, boolean waiting) {
        var book = journal(medic, true);
        book.putString("AidPlan", action + "　" + reason);
        book.putLong("AidAt", medic.level().getGameTime());
        book.putString("AidWorld", medic.level().dimension().location().toString());
        book.putInt("AidDuration", waiting ? 100 : 160);
    }

    public static String thought(Mob medic) {
        var book = journal(medic, false);
        long age = medic.level().getGameTime() - book.getLong("AidAt");
        return age >= 0 && age < book.getInt("AidDuration")
                && medic.level().dimension().location().toString().equals(book.getString("AidWorld"))
                ? book.getString("AidPlan") : "";
    }

    static double cost(Mob medic, BlockPos at) {
        var book = journal(medic, false);
        long age = medic.level().getGameTime() - book.getLong("MedicineAt");
        boolean familiar = age >= 0 && age < 24000 && book.getLong("MedicineShelf") == at.asLong()
                && medic.level().dimension().location().toString().equals(book.getString("MedicineWorld"));
        return NpcDiagnosis.extra(medic, at) - (familiar ? .5 : 0);
    }

    static void collecting(Mob medic, BlockPos at, int options) {
        consider(medic, "取药", "到 " + at.toShortString() + " 取一份合用的补给，再回伤员身边复查。", false);
    }

    static void collected(Mob medic, BlockPos at) {
        var book = journal(medic, true);
        book.putLong("MedicineShelf", at.asLong());
        book.putLong("MedicineAt", medic.level().getGameTime());
        book.putString("MedicineWorld", medic.level().dimension().location().toString());
    }

    static void missed(Mob medic, BlockPos at, boolean blocked) {
        if (blocked) NpcDiagnosis.failed(medic, at);
        else {
            var book = journal(medic, false);
            if (book.getLong("MedicineShelf") == at.asLong()
                    && medic.level().dimension().location().toString().equals(book.getString("MedicineWorld")))
                book.remove("MedicineWorld");
        }
        consider(medic, "重查补给", blocked ? "这条路走不通，换个地方取药。" : "原来的补给已不可用，换个地方找。", true);
    }
}
