package pl.mrstudios.deathrun.harbor;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.*;

final class SkyGenerator extends ChunkGenerator {
    private final SkyScene scene;
    private final BlockData[] materials;
    SkyGenerator(SkyScene scene){
        this.scene=scene;
        materials=scene.colors().stream().map(k->Bukkit.createBlockData("minecraft:"+k)).toArray(BlockData[]::new);
    }
    @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo world){
        Biome biome=scene.path==SkyPath.BELLS?Biome.SNOWY_SLOPES:Biome.FLOWER_FOREST;
        return new BiomeProvider(){
            @Override public Biome getBiome(WorldInfo i,int x,int y,int z){return biome;}
            @Override public List<Biome> getBiomes(WorldInfo i){return List.of(biome);}
        };
    }
    @Override public void generateNoise(WorldInfo world,Random unused,int cx,int cz,ChunkData data){
        short[] chunk=scene.chunk(cx,cz);
        if(chunk==null)return;
        for(int k=0;k<chunk.length;k++){
            int id=chunk[k];
            if(id!=0)data.setBlock(k&15,(k>>8)+KiteRoute.Y+SkyScene.LOW,(k>>4)&15,materials[id]);
        }
    }
}
