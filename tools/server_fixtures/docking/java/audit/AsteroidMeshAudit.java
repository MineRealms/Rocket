package cn.minerealms.ImmersiveAstra.belt.asteroid;

import net.minecraft.core.BlockPos;

/** Client-independent CPU geometry and subscription round trip on a real mined rock. */
public final class AsteroidMeshAudit {
    public static void verify(AsteroidShape original, BlockPos mined) {
        var copy = AsteroidShape.from(original.describe());
        var rock = copy.rock();
        int x = mined.getX()-rock.x(), y = mined.getY()-rock.y(), z = mined.getZ()-rock.z();
        if (copy.material(x,y,z)==0) throw new AssertionError("missing surface before edits");
        var mesh = AsteroidMesh.bake(copy,copy.extent());
        var section = mesh.sections.stream().filter(s -> s.x==(x>>4) && s.y==(y>>4) && s.z==(z>>4)).findFirst().orElseThrow();
        Object revision = copy.sectionRevision(section.x,section.y,section.z);
        copy.edits.read(original.edits.save());
        var grid = AsteroidMesh.Grid.bake(copy,section,1);
        if (revision==grid.sectionRevision() || copy.material(x,y,z)!=0 || grid.faces().length==0)
            throw new AssertionError("stale edited section");
        for (int i=-16;i<=16;i++) for(int j=-16;j<=16;j++) for(int k=-16;k<=16;k++) {
            if (copy.material(x+i,y+j,z+k)!=original.material(x+i,y+j,z+k))
                throw new AssertionError("client and server disagree on material");
        }
        System.out.println("ASTEROID_AUDIT PASS transmitted shape and edits agree at 35937 positions and invalidate the mined mesh");
    }
}
