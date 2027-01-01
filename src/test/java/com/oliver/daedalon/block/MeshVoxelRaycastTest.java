package com.oliver.daedalon.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class MeshVoxelRaycastTest {
    @Test void gridTraversalMatchesVanillaBoxHitsFromInsideOutsideAndAcrossCells() {
        Random random=new Random(172410);
        BlockPos origin=new BlockPos(-17,-32,48);
        Vec3 anchor=Vec3.atLowerCornerOf(origin);
        for(String name:new String[]{"urn_diota","hedra_3m","artemis_statue","lantern_suspension_half_chain_small"}) {
            VoxelShape mesh=MeshVoxelShapes.shape(name);
            VoxelShape reference=mesh.move(0,0,0);
            var box=mesh.bounds();
            var centre=box.getCenter();
            for(int i=0;i<100;i++) {
                Vec3 a=centre.add((random.nextDouble()-.5)*box.getXsize()*2,
                        (random.nextDouble()-.5)*box.getYsize()*2,(random.nextDouble()-.5)*box.getZsize()*2);
                Vec3 b=centre.add((random.nextDouble()-.5)*box.getXsize()*2,
                        (random.nextDouble()-.5)*box.getYsize()*2,(random.nextDouble()-.5)*box.getZsize()*2);
                if(i%4==0)b=new Vec3(a.x,b.y,a.z);
                if(i<6) {
                    double x = switch(i%3) {case 0 -> box.minX; case 1 -> box.maxX; default -> centre.x;};
                    a=new Vec3(x,box.maxY+1,centre.z);
                    b=new Vec3(x,box.minY-1,centre.z);
                    if(i>=3) {Vec3 t=a;a=b;b=t;}
                }
                var wanted=reference.clip(a.add(anchor),b.add(anchor),origin);
                var actual=mesh.clip(a.add(anchor),b.add(anchor),origin);
                assertEquals(wanted==null,actual==null,name+" ray "+i);
                if(wanted!=null) {
                    assertEquals(wanted.getDirection(),actual.getDirection(),name+" face "+i);
                    assertEquals(wanted.isInside(),actual.isInside(),name+" inside "+i);
                    assertTrue(wanted.getLocation().distanceToSqr(actual.getLocation())<1e-14,name+" point "+i);
                }
            }
        }
    }
}
